package net.stoppedwumm.trfj.nodes;

import java.net.InetSocketAddress;
import java.time.Duration;
import java.util.*;

public final class NodeRegistry {
    private final Map<String, Node> nodes = new LinkedHashMap<>();
    private final long ttl;
    private final long retryDelay;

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

    /** Reserve the least busy live node; rotate equally busy nodes. */
    public synchronized Node acquire(Set<String> excluded) {
        long now = System.nanoTime();
        prune(now);
        Node selected = null;
        for (Node node : nodes.values()) {
            if (excluded.contains(node.id()) || (node.failed && now - node.failedAt < retryDelay)) continue;
            if (selected == null || node.active < selected.active) selected = node;
        }
        if (selected != null) {
            selected.active++;
            nodes.remove(selected.id());
            nodes.put(selected.id(), selected);
        }
        return selected;
    }

    public synchronized void release(Node node, boolean connectFailed) {
        node.active--;
        if (connectFailed) {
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
}
