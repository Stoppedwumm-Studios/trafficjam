package net.stoppedwumm.trfj;

import java.io.IOException;
import java.net.Socket;
import java.util.HashSet;
import java.util.Set;
import java.util.logging.Logger;
import net.stoppedwumm.trfj.nodes.Node;
import net.stoppedwumm.trfj.nodes.NodeRegistry;
import net.stoppedwumm.trfj.shared.TcpRelay;

public final class Listener {
    private static final Logger LOG = Logger.getLogger(Listener.class.getName());
    private final NodeRegistry nodes;
    private volatile int connectTimeoutMs;
    private volatile boolean paused;
    private final TrafficStats stats = new TrafficStats();

    public Listener(NodeRegistry nodes, int connectTimeoutMs) {
        this.nodes = nodes;
        this.connectTimeoutMs = connectTimeoutMs;
    }

    public TrafficStats stats() { return stats; }
    public int connectTimeoutMs() { return connectTimeoutMs; }
    public void connectTimeoutMs(int value) { connectTimeoutMs = value; }
    public boolean paused() { return paused; }
    public void paused(boolean value) { paused = value; }

    public void handle(Socket client) { handle(client, new byte[0]); }

    public void handle(Socket client, byte[] prefix) {
        stats.accepted.increment();
        stats.active.increment();
        try (client) {
            if (paused) {
                stats.unavailable.increment();
                return;
            }
            client.setTcpNoDelay(true);
            Set<String> attempted = new HashSet<>();
            Node node;
            while ((node = nodes.acquire(attempted)) != null) {
                attempted.add(node.id());
                boolean connected = false;
                try (Socket backend = new Socket()) {
                    backend.setTcpNoDelay(true);
                    backend.connect(node.endpoint(), connectTimeoutMs);
                    connected = true;
                    nodes.connected(node);
                    stats.connected.increment();
                    TcpRelay.relay(client, backend, prefix, stats.upstream::add, stats.downstream::add);
                    return;
                } catch (IOException e) {
                    LOG.fine("Backend " + node.id() + ": " + e.getMessage());
                    if (connected) return;
                    stats.backendFailures.increment();
                } finally {
                    nodes.release(node, !connected);
                }
            }
            stats.unavailable.increment();
        } catch (IOException e) {
            LOG.fine("Client disconnected: " + e.getMessage());
        } finally {
            stats.active.decrement();
        }
    }
}
