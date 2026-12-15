package net.stoppedwumm.trfj.nodes;

import java.net.InetSocketAddress;

/** One registered backend. Mutable fields are guarded by NodeRegistry. */
public final class Node {
    private final String id;
    private final InetSocketAddress endpoint;
    long lastSeen;
    long failedAt;
    boolean failed;
    int active;
    long successful;
    long failures;

    Node(String id, InetSocketAddress endpoint, long now) {
        this.id = id;
        this.endpoint = endpoint;
        this.lastSeen = now;
    }

    public String id() { return id; }
    public InetSocketAddress endpoint() { return endpoint; }
}
