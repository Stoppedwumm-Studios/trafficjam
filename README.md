# trafficjam

A Java 21 layer-4 TCP load balancer with distributed agents.

## Architecture

```text
                     separate authenticated control port
Agent 1 -------------------------> Coordinator <------------------------- Agent 2

Client <==== TCP ====> Coordinator <==== TCP ====> Backend 1 or Backend 2
                                                     (one per connection)
```

The `server` module is the coordinator. The `agent` module runs alongside an existing TCP service on each node. It registers a stable node ID, IP address and service port, then refreshes its registration periodically. The `shared` module contains configuration, the framed control protocol and TCP relay.

The coordinator connects directly to the advertised backend address and port, choosing the least active live node and rotating ties. Both byte streams are copied concurrently, including TCP half-closes. HTTP, TLS, SSH, Minecraft Java and other TCP protocols need no TrafficJam-specific client. This is a TCP stream proxy, not raw IP packet forwarding: each hop has a separate TCP connection, and the backend sees the coordinator's IP. There is no HTTP parsing, TLS termination, UDP support, or per-request balancing within an existing connection.

## Build

Requires Java 21 and the included Gradle wrapper.

```sh
./gradlew build :server:installDist :agent:installDist
```

Copy each corresponding `build/install/server` or `build/install/agent` directory to its machine. Configuration can come from an optional Java properties file (first command-line argument) and/or environment variables prefixed with `TRAFFICJAM_`. Environment variables take precedence.

## Coordinator

Copy `config/coordinator.example.properties` to `coordinator.properties`. Set `CONTROL_BIND` to the coordinator's private/VPN IP for remote agents. The data listener defaults to port 8080, the registration listener to 9090.

```sh
# Generate a secret once, then distribute it securely to all trusted agents.
export TRAFFICJAM_TOKEN="$(openssl rand -hex 32)"
./server/build/install/server/bin/server coordinator.properties
```

## Node

Run your existing application on the backend port (for example 8081). It must listen on an interface reachable by the coordinator. Copy `config/agent.example.properties` to `agent.properties` on each node, change the coordinator host and use a unique stable NODE_ID.

```properties
COORDINATOR_HOST=10.0.0.10
CONTROL_PORT=9090
NODE_ID=node-1
ADDRESS_MODE=local
NODE_ADDRESS=10.0.0.21
BACKEND_PORT=8081
HEARTBEAT_SECONDS=5
```

```sh
# Set TRAFFICJAM_TOKEN to the same securely distributed secret.
./agent/build/install/agent/bin/agent agent.properties
```

- LOCAL mode: with a blank NODE_ADDRESS, the agent reports the local interface IP selected when connecting to the coordinator.
- PUBLIC mode: set NODE_ADDRESS to your public IPv4/IPv6 address, or leave it blank to let the coordinator use the source IP of the control connection.
- An explicit NODE_ADDRESS takes precedence in both modes. IPs must be literals.
- BACKEND_PORT is the port reachable by the coordinator, not necessarily the agent's local application port when NAT is involved.

Public or private IP advertisement does not establish a tunnel. If NAT/firewalls block the backend, open the relevant port to the coordinator or use a VPN. Multiple nodes can advertise distinct ports on the same host if necessary.

## Health, failover and security

Agents re-register every 5 seconds by default; the coordinator removes expired registrations after 20 seconds. An unsuccessful backend TCP connect temporarily excludes that node (2 seconds) and tries another registered node. Once a connection succeeds, it remains on that node until closed; broken existing connections are not replayed. The heartbeat tracks agent availability, not application-level health.

Use a strong shared token (at least 16 characters); all authenticated agents are trusted to advertise backend IPs. The default control listener is loopback-only. For remote use, restrict control and backend ports to the required peers and use an encrypted private network or enable control TLS. Without TLS the control token is sent in plaintext.

For TLS, set CONTROL_TLS=true on the coordinator and agents. Supply a server certificate via the standard JVM `javax.net.ssl.keyStore` / `javax.net.ssl.keyStorePassword` properties and trust the certificate on agents via the JVM trust store. The agent checks the certificate hostname against COORDINATOR_HOST. Use protected JVM configuration (or JAVA_OPTS) to supply those settings. Client-facing TLS, if present, passes through unchanged.

## Tests

```sh
./gradlew test
```

## Docker Compose HTTP demo

Start one coordinator, three HTTP backends and three agents:

```sh
docker compose up --build -d
docker compose run --rm smoke
curl -i http://localhost:8080/
```

The automated smoke test verifies HTTP forwarding, backend distribution,
binary POST echo and persistent TCP connection affinity. See
[demo/README.md](demo/README.md) for failover, recovery and cleanup.
