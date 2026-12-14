package net.stoppedwumm.trfj.conf;

import net.stoppedwumm.trfj.shared.Config;
import java.io.IOException;

public record ServerConfig(
        String bind, int port, String controlBind, int controlPort, String token,
        boolean controlTls, int maxConnections, int maxControlConnections,
        int connectTimeoutMs, int heartbeatTtlSeconds) {

    public static ServerConfig load(String[] args) throws IOException {
        Config c = new Config(args);
        return new ServerConfig(
                c.get("BIND", "0.0.0.0"), c.port("PORT", 8080),
                c.get("CONTROL_BIND", "127.0.0.1"), c.port("CONTROL_PORT", 9090),
                c.token(), c.flag("CONTROL_TLS", false),
                c.number("MAX_CONNECTIONS", 1024, 1, 100000),
                c.number("MAX_CONTROL_CONNECTIONS", 128, 1, 10000),
                c.number("CONNECT_TIMEOUT_MS", 2000, 1, 60000),
                c.number("HEARTBEAT_TTL_SECONDS", 20, 2, 3600));
    }
}
