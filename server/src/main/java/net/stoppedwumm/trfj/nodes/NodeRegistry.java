package net.stoppedwumm.trfj.nodes;

import java.net.InetSocketAddress;
import java.time.Duration;
import java.util.*;

public final class NodeRegistry {
    private final Map<String, Node> nodes = new LinkedHashMap<>();
    private final Set<String> drained = new HashSet<>();
    private long ttl;
    private final long retryDelay;
    private boolean roundRobin;

    public NodeRegistry(Duration ttl, Duration retryDelay) {
        this.ttl = ttl.toNanos();
        this.retryDelay = retryDelay.toNanos();
    }

    public synchronized void register(String id, InetSocketAddress endpoint) {
        long now = System.nanoTime();
        prune(now);
        Node existing = nodes.get(id);
        if (existing != null && existing.endpoint().equals(endpoint)) {
            existing.lastSeen = now;
        } else {
            nodes.put(id, new Node(id, endpoint, now));
        }
    }

    public synchronized Node acquire(Set<String> excluded) {
        long now = System.nanoTime();
        prune(now);
        Node selected = null;
        for (Node node : nodes.values()) {
            if (excluded.contains(node.id()) || drained.contains(node.id())
                    || (node.failed && now - node.failedAt < retryDelay)) continue;
            if (selected == null || (!roundRobin && node.active < selected.active)) selected = node;
        }
        if (selected != null) {
            selected.active++;
            nodes.remove(selected.id());
            nodes.put(selected.id(), selected);
        }
        return selected;
    }

    public synchronized void connected(Node node) { node.successful++; }

    public synchronized void release(Node node, boolean connectFailed) {
        node.active--;
        if (connectFailed) {
            node.failures++;
            node.failed = true;
            node.failedAt = System.nanoTime();
        }
    }

    private void prune(long now) {
        nodes.values().removeIf(node -> now - node.lastSeen >= ttl);
    }

    public synchronized int size() {
        prune(System.nanoTime());
        return nodes.size();
    }

    public synchronized int ttlSeconds() { return (int) Duration.ofNanos(ttl).toSeconds(); }
    public synchronized void ttlSeconds(int seconds) { ttl = Duration.ofSeconds(seconds).toNanos(); }
    public synchronized String algorithm() { return roundRobin ? "round-robin" : "least-connections"; }
    public synchronized void algorithm(String value) {
        if (!value.equals("round-robin") && !value.equals("least-connections")) {
            throw new IllegalArgumentException("Expected round-robin or least-connections");
        }
        roundRobin = value.equals("round-robin");
    }

    public synchronized void drain(String id, boolean value) {
        if (value) {
            prune(System.nanoTime());
            if (!nodes.containsKey(id)) throw new IllegalArgumentException("Unknown live node: " + id);
            drained.add(id);
        } else if (!drained.remove(id)) {
            throw new IllegalArgumentException("Node is not drained: " + id);
        }
    }

    public synchronized String status() {
        long now = System.nanoTime();
        prune(now);
        StringBuilder result = new StringBuilder("Registered nodes: ").append(nodes.size()).append('\n');
        for (Node n : nodes.values()) {
            String state = drained.contains(n.id()) ? "DRAINED" :
                    n.failed && now - n.failedAt < retryDelay ? "COOLDOWN" : "REGISTERED";
            result.append(String.format("%s  %s  %s  active=%d  connected=%d  failures=%d  heartbeat=%dms%n",
                    n.id(), n.endpoint(), state, n.active, n.successful, n.failures,
                    Duration.ofNanos(now - n.lastSeen).toMillis()));
        }
        if (!drained.isEmpty()) result.append("Drain list: ").append(drained).append('\n');
        return result.toString();
    }
}
