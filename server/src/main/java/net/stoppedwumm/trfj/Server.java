package net.stoppedwumm.trfj;

import java.io.*;
import java.net.*;
import java.time.Duration;
import java.util.concurrent.Semaphore;
import java.util.logging.Logger;
import javax.net.ssl.SSLServerSocketFactory;
import net.stoppedwumm.trfj.conf.ServerConfig;
import net.stoppedwumm.trfj.nodes.NodeRegistry;
import net.stoppedwumm.trfj.shared.Registration;

public final class Server {
    private static final Logger LOG = Logger.getLogger(Server.class.getName());

    public static void main(String[] args) throws IOException {
        ServerConfig config = ServerConfig.load(args);
        NodeRegistry nodes = new NodeRegistry(Duration.ofSeconds(config.heartbeatTtlSeconds()), Duration.ofSeconds(2));
        Listener listener = new Listener(nodes, config.connectTimeoutMs());
        AdminServer admin = AdminServer.load(args, listener, nodes, config);
        if (admin != null) LOG.info("Password-protected TLS management enabled on the data port");
        try (ServerSocket data = new ServerSocket();
             ServerSocket control = config.controlTls()
                    ? SSLServerSocketFactory.getDefault().createServerSocket() : new ServerSocket()) {
            data.bind(new InetSocketAddress(config.bind(), config.port()));
            control.bind(new InetSocketAddress(config.controlBind(), config.controlPort()));
            LOG.info("TCP data listener: " + data.getLocalSocketAddress()
                    + "; agent control: " + control.getLocalSocketAddress());
            if (!config.controlTls() && !control.getInetAddress().isLoopbackAddress()) {
                LOG.warning("Control TLS disabled. Use only a trusted private network or encrypted VPN.");
            }

            Thread.startVirtualThread(() -> {
                try {
                    accept(control, config.maxControlConnections(), socket -> register(socket, config, nodes));
                } catch (IOException e) {
                    LOG.severe("Control listener stopped: " + e.getMessage());
                    try { data.close(); } catch (IOException ignored) {}
                }
            });
            accept(data, config.maxConnections(), admin == null ? listener::handle : admin::dispatch);
        }
    }

    private static void register(Socket socket, ServerConfig config, NodeRegistry nodes) {
        try (socket) {
            socket.setSoTimeout(5000);
            var in = new DataInputStream(socket.getInputStream());
            var out = new DataOutputStream(socket.getOutputStream());
            Registration registration = Registration.read(in, config.token());
            var endpoint = registration.endpoint(socket.getInetAddress());
            nodes.register(registration.id(), endpoint);
            out.writeBoolean(true);
            out.flush();
        } catch (IOException | IllegalArgumentException e) {
            LOG.fine("Rejected agent registration: " + e.getMessage());
        }
    }

    private static void accept(ServerSocket server, int limit, java.util.function.Consumer<Socket> handler)
            throws IOException {
        Semaphore slots = new Semaphore(limit);
        while (!server.isClosed()) {
            Socket socket = server.accept();
            if (!slots.tryAcquire()) {
                socket.close();
                continue;
            }
            Thread.startVirtualThread(() -> {
                try (socket) {
                    handler.accept(socket);
                } catch (IOException e) {
                    LOG.fine(e.getMessage());
                } finally {
                    slots.release();
                }
            });
        }
    }
}
