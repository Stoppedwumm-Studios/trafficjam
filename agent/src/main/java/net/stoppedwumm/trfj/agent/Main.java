package net.stoppedwumm.trfj.agent;

import java.io.*;
import java.net.*;
import java.util.logging.Logger;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.SSLSocketFactory;
import net.stoppedwumm.trfj.shared.Config;
import net.stoppedwumm.trfj.shared.Registration;
import net.stoppedwumm.trfj.shared.Registration.AddressMode;

public final class Main {
    private static final Logger LOG = Logger.getLogger(Main.class.getName());

    public static void main(String[] args) throws IOException, InterruptedException {
        Config c = new Config(args);
        String coordinator = c.required("COORDINATOR_HOST");
        int controlPort = c.port("CONTROL_PORT", 9090);
        String token = c.token();
        String id = c.required("NODE_ID");
        AddressMode mode = AddressMode.parse(c.get("ADDRESS_MODE", "local"));
        String configuredAddress = c.get("NODE_ADDRESS", "");
        int backendPort = c.port("BACKEND_PORT", 8081);
        boolean tls = c.flag("CONTROL_TLS", false);
        int heartbeatMs = c.number("HEARTBEAT_SECONDS", 5, 1, 3600) * 1000;
        // Validate configuration up front; the actual local address is selected on connect.
        new Registration(id, mode, configuredAddress.isEmpty() && mode == AddressMode.LOCAL
                ? "127.0.0.1" : configuredAddress, backendPort);
        boolean registered = false;

        while (!Thread.currentThread().isInterrupted()) {
            try (Socket socket = connect(coordinator, controlPort, tls)) {
                String address = configuredAddress;
                if (address.isEmpty() && mode == AddressMode.LOCAL) {
                    address = socket.getLocalAddress().getHostAddress().split("%", 2)[0];
                }
                var registration = new Registration(id, mode, address, backendPort);
                registration.write(new DataOutputStream(socket.getOutputStream()), token);
                if (!new DataInputStream(socket.getInputStream()).readBoolean()) {
                    throw new IOException("Registration rejected");
                }
                if (!registered) {
                    LOG.info("Registered " + id + " (" + mode + ", "
                            + (address.isEmpty() ? "coordinator-observed IP" : address) + ":" + backendPort + ")");
                }
                registered = true;
            } catch (IOException e) {
                if (registered) LOG.warning("Lost coordinator connection");
                LOG.warning("Registration failed: " + e.getMessage());
                registered = false;
            }
            Thread.sleep(heartbeatMs);
        }
    }

    private static Socket connect(String host, int port, boolean tls) throws IOException {
        Socket raw = new Socket();
        try {
            raw.connect(new InetSocketAddress(host, port), 5000);
            raw.setSoTimeout(5000);
            if (!tls) return raw;
            SSLSocketFactory factory = (SSLSocketFactory) SSLSocketFactory.getDefault();
            SSLSocket secured = (SSLSocket) factory.createSocket(raw, host, port, true);
            secured.setSoTimeout(5000);
            var params = secured.getSSLParameters();
            params.setEndpointIdentificationAlgorithm("HTTPS");
            secured.setSSLParameters(params);
            secured.startHandshake();
            return secured;
        } catch (IOException | RuntimeException e) {
            try { raw.close(); } catch (IOException ignored) {}
            throw e;
        }
    }
}
