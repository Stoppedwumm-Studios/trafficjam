package net.stoppedwumm.trfj;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.*;
import java.util.*;
import java.util.concurrent.Semaphore;
import java.util.logging.Logger;
import javax.net.ssl.*;
import net.stoppedwumm.trfj.conf.ServerConfig;
import net.stoppedwumm.trfj.nodes.NodeRegistry;
import net.stoppedwumm.trfj.shared.AdminProtocol;
import net.stoppedwumm.trfj.shared.Config;

public final class AdminServer {
    private static final Logger LOG = Logger.getLogger(AdminServer.class.getName());
    private final SSLContext tls;
    private final byte[] password;
    private final Listener listener;
    private final NodeRegistry nodes;
    private final ServerConfig server;
    private final int sniffMs;
    private final Semaphore sessions = new Semaphore(8);

    private AdminServer(SSLContext tls, byte[] password, Listener listener,
                        NodeRegistry nodes, ServerConfig server, int sniffMs) {
        this.tls = tls;
        this.password = password;
        this.listener = listener;
        this.nodes = nodes;
        this.server = server;
        this.sniffMs = sniffMs;
    }

    public static AdminServer load(String[] args, Listener listener, NodeRegistry nodes,
                                   ServerConfig server) throws IOException {
        Config config = new Config(args);
        String password = config.get("ADMIN_PASSWORD", "");
        if (password.isEmpty()) return null;
        if (password.length() < 12 || password.length() > 1024) {
            throw new IllegalArgumentException("ADMIN_PASSWORD must be 12-1024 characters");
        }
        char[] storePassword = config.required("ADMIN_KEYSTORE_PASSWORD").toCharArray();
        try {
            KeyStore store = KeyStore.getInstance("PKCS12");
            try (var in = Files.newInputStream(Path.of(config.required("ADMIN_KEYSTORE")))) {
                store.load(in, storePassword);
            }
            KeyManagerFactory km = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm());
            km.init(store, storePassword);
            SSLContext context = SSLContext.getInstance("TLS");
            context.init(km.getKeyManagers(), null, null);
            return new AdminServer(context, password.getBytes(StandardCharsets.UTF_8),
                    listener, nodes, server, config.number("ADMIN_SNIFF_MS", 200, 10, 5000));
        } catch (GeneralSecurityException e) {
            throw new IOException("Cannot initialize management TLS", e);
        } finally {
            Arrays.fill(storePassword, '\0');
        }
    }

    /** Read only until first mismatch, then replay every consumed byte to the backend. */
    public void dispatch(Socket socket) {
        try {
            var input = socket.getInputStream();
            var prefix = new ByteArrayOutputStream();
            long deadline = System.nanoTime() + sniffMs * 1_000_000L;
            for (byte expected : AdminProtocol.MAGIC) {
                long remaining = deadline - System.nanoTime();
                if (remaining <= 0) break;
                socket.setSoTimeout((int) Math.max(1, (remaining + 999_999L) / 1_000_000L));
                int next;
                try { next = input.read(); }
                catch (SocketTimeoutException e) { break; }
                if (next == -1) break;
                prefix.write(next);
                if (next != Byte.toUnsignedInt(expected)) break;
            }
            socket.setSoTimeout(0);
            byte[] consumed = prefix.toByteArray();
            if (Arrays.equals(consumed, AdminProtocol.MAGIC)) {
                if (!sessions.tryAcquire()) return;
                try { manage(socket); }
                finally { sessions.release(); }
            } else {
                listener.handle(socket, consumed);
            }
        } catch (IOException e) {
            LOG.fine("Management demultiplex: " + e.getMessage());
        }
    }

    private void manage(Socket raw) throws IOException {
        raw.setSoTimeout(5000);
        // Prefix is consumed from the unbuffered socket; TLS starts at the next byte.
        try (SSLSocket socket = (SSLSocket) tls.getSocketFactory().createSocket(raw, (InputStream)null, true)) {
            socket.setUseClientMode(false);
            socket.setEnabledProtocols(new String[]{"TLSv1.3", "TLSv1.2"});
            socket.setSoTimeout(5000);
            socket.startHandshake();
            var in = new DataInputStream(socket.getInputStream());
            var out = new DataOutputStream(socket.getOutputStream());
            byte[] supplied = in.readUTF().getBytes(StandardCharsets.UTF_8);
            boolean authenticated = MessageDigest.isEqual(password, supplied);
            Arrays.fill(supplied, (byte)0);
            if (!authenticated) {
                LOG.warning("Rejected management login from " + raw.getInetAddress());
                try { Thread.sleep(1000); }
                catch (InterruptedException e) { Thread.currentThread().interrupt(); }
                out.writeBoolean(false);
                out.flush();
                return;
            }
            out.writeBoolean(true);
            out.flush();
            socket.setSoTimeout(300_000);
            while (true) {
                String command = in.readUTF();
                if (command.equals("quit")) return;
                AdminProtocol.writeReply(out, execute(command));
            }
        }
    }

    private String execute(String command) {
        try {
            String[] parts = command.trim().split("\\s+");
            return switch (parts[0]) {
                case "stats" -> listener.stats().report();
                case "status" -> "Coordinator: " + (listener.paused() ? "PAUSED" : "RUNNING") + "\n" + nodes.status();
                case "settings" -> settings();
                case "set" -> {
                    if (parts.length != 3) throw new IllegalArgumentException("Usage: set <setting> <value>");
                    switch (parts[1]) {
                        case "algorithm" -> nodes.algorithm(parts[2]);
                        case "connect-timeout-ms" -> listener.connectTimeoutMs(range(parts[2], 1, 60000));
                        case "heartbeat-ttl-seconds" -> nodes.ttlSeconds(range(parts[2], 2, 3600));
                        case "paused" -> {
                            if (!parts[2].equals("true") && !parts[2].equals("false")) {
                                throw new IllegalArgumentException("Expected true or false");
                            }
                            listener.paused(Boolean.parseBoolean(parts[2]));
                        }
                        default -> throw new IllegalArgumentException("Unknown or read-only setting");
                    }
                    LOG.info("Management changed " + parts[1] + " to " + parts[2]);
                    yield "OK (until restart)\n" + settings();
                }
                case "drain", "enable" -> {
                    if (parts.length != 2) throw new IllegalArgumentException("Expected node ID");
                    nodes.drain(parts[1], parts[0].equals("drain"));
                    LOG.info("Management " + parts[0] + " " + parts[1]);
                    yield "OK (until restart)\n" + nodes.status();
                }
                default -> "ERROR: unknown command";
            };
        } catch (IllegalArgumentException e) {
            return "ERROR: " + e.getMessage();
        }
    }

    private static int range(String text, int min, int max) {
        int n = Integer.parseInt(text);
        if (n < min || n > max) throw new IllegalArgumentException("Expected " + min + ".." + max);
        return n;
    }

    private String settings() {
        return "algorithm=" + nodes.algorithm()
                + "\nconnect-timeout-ms=" + listener.connectTimeoutMs()
                + "\nheartbeat-ttl-seconds=" + nodes.ttlSeconds()
                + "\npaused=" + listener.paused()
                + "\nData port (read-only): " + server.port()
                + "\nControl port (read-only): " + server.controlPort()
                + "\nMax data-port connections (read-only): " + server.maxConnections()
                + "\nManagement prefix timeout (read-only): " + sniffMs + "ms\n";
    }
}
