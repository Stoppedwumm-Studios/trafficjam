package net.stoppedwumm.trfj.admin;

import java.io.*;
import java.net.*;
import java.util.Arrays;
import javax.net.ssl.*;
import net.stoppedwumm.trfj.shared.AdminProtocol;

/** Standalone, dependency-free terminal management client. */
public final class Main {
    public static void main(String[] args) {
        try {
            run(args);
        } catch (Exception e) {
            System.err.println("Management connection failed: " + e.getMessage());
            System.exit(1);
        }
    }

    private static void run(String[] args) throws IOException {
        if (args.length != 2 && !(args.length >= 4 && args[2].equals("--command"))) {
            throw new IllegalArgumentException("Usage: java -jar trafficjam-admin.jar HOST PORT [--command COMMAND]");
        }
        String host = args[0];
        int port = Integer.parseInt(args[1]);
        Console console = System.console();
        String env = System.getenv("TRAFFICJAM_ADMIN_PASSWORD");
        char[] password;
        if (env != null) password = env.toCharArray();
        else if (console != null) password = console.readPassword("Management password: ");
        else throw new IOException("No terminal; set TRAFFICJAM_ADMIN_PASSWORD for automation");
        if (password == null) throw new EOFException("No password supplied");

        try (Socket raw = new Socket()) {
            raw.connect(new InetSocketAddress(host, port), 5000);
            raw.setSoTimeout(5000);
            raw.getOutputStream().write(AdminProtocol.MAGIC);
            raw.getOutputStream().flush();
            SSLSocketFactory factory = (SSLSocketFactory) SSLSocketFactory.getDefault();
            try (SSLSocket socket = (SSLSocket) factory.createSocket(raw, host, port, true)) {
                socket.setEnabledProtocols(new String[]{"TLSv1.3", "TLSv1.2"});
                var params = socket.getSSLParameters();
                params.setEndpointIdentificationAlgorithm("HTTPS");
                socket.setSSLParameters(params);
                socket.setSoTimeout(5000);
                socket.startHandshake();
                var in = new DataInputStream(socket.getInputStream());
                var out = new DataOutputStream(socket.getOutputStream());
                out.writeUTF(new String(password));
                Arrays.fill(password, '\0');
                out.flush();
                if (!in.readBoolean()) throw new IOException("Wrong password");
                if (args.length > 2) {
                    String result = request(in, out, String.join(" ", Arrays.copyOfRange(args, 3, args.length)));
                    System.out.println(result);
                    if (result.startsWith("ERROR:")) System.exit(2);
                    out.writeUTF("quit");
                    out.flush();
                    return;
                }
                if (console == null) throw new IOException("Interactive mode requires a terminal");
                System.out.println("Connected securely to " + host + ":" + port);
                while (true) {
                    System.out.println("""
                            \nTRAFFICJAM ADMIN
                            1  Dashboard / node status
                            2  Traffic statistics
                            3  Settings
                            4  Change setting
                            5  Drain node
                            6  Enable drained node
                            7  Pause new connections
                            8  Resume new connections
                            q  Disconnect
                            """);
                    String choice = console.readLine("trafficjam> ");
                    if (choice == null || choice.equalsIgnoreCase("q")) break;
                    String command = switch (choice.trim()) {
                        case "1" -> "status";
                        case "2" -> "stats";
                        case "3" -> "settings";
                        case "4" -> {
                            System.out.println(request(in, out, "settings"));
                            System.out.println("Writable: algorithm, connect-timeout-ms, heartbeat-ttl-seconds, paused");
                            String key = console.readLine("Setting: ");
                            String value = console.readLine("Value: ");
                            yield key == null || value == null ? null : "set " + key.trim() + " " + value.trim();
                        }
                        case "5", "6" -> {
                            System.out.println(request(in, out, "status"));
                            String id = console.readLine("Node ID: ");
                            yield id == null ? null : (choice.trim().equals("5") ? "drain " : "enable ") + id.trim();
                        }
                        case "7" -> "set paused true";
                        case "8" -> "set paused false";
                        default -> null;
                    };
                    if (command != null) System.out.println(request(in, out, command));
                }
                out.writeUTF("quit");
                out.flush();
            }
        } finally {
            Arrays.fill(password, '\0');
        }
    }

    private static String request(DataInputStream in, DataOutputStream out, String command) throws IOException {
        out.writeUTF(command);
        out.flush();
        return AdminProtocol.readReply(in);
    }
}
