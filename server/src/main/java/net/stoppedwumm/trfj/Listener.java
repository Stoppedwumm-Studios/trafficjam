package net.stoppedwumm.trfj;

import java.io.IOException;
import java.net.Socket;
import java.util.HashSet;
import java.util.Set;
import java.util.logging.Logger;
import net.stoppedwumm.trfj.nodes.Node;
import net.stoppedwumm.trfj.nodes.NodeRegistry;
import net.stoppedwumm.trfj.shared.TcpRelay;

/** Public data plane. Never writes protocol-specific messages to clients. */
public final class Listener {
    private static final Logger LOG = Logger.getLogger(Listener.class.getName());
    private final NodeRegistry nodes;
    private final int connectTimeoutMs;

    public Listener(NodeRegistry nodes, int connectTimeoutMs) {
        this.nodes = nodes;
        this.connectTimeoutMs = connectTimeoutMs;
    }

    public void handle(Socket client) {
        try (client) {
            client.setTcpNoDelay(true);
            Set<String> attempted = new HashSet<>();
            Node node;
            // Fail over only before forwarding any bytes.
            while ((node = nodes.acquire(attempted)) != null) {
                attempted.add(node.id());
                boolean connected = false;
                try (Socket backend = new Socket()) {
                    backend.setTcpNoDelay(true);
                    backend.connect(node.endpoint(), connectTimeoutMs);
                    connected = true;
                    TcpRelay.relay(client, backend);
                    return;
                } catch (IOException e) {
                    LOG.fine("Backend " + node.id() + ": " + e.getMessage());
                    if (connected) return;
                } finally {
                    nodes.release(node, !connected);
                }
            }
            // No backend: close without corrupting arbitrary application protocols.
        } catch (IOException e) {
            LOG.fine("Client disconnected: " + e.getMessage());
        }
    }
}
