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

## Same-port administration

The optional management interface uses the **normal load balancer TCP port** (8080 by default).
A reserved binary prefix identifies management connections, followed by TLS and password
authentication. Other connections are proxied with all inspected bytes replayed.
Management is disabled by default; setting a password requires a PKCS#12 TLS key store.

### Configure the coordinator

For a local test, create a certificate (for production use a certificate matching your
coordinator hostname and trust it on the client):

```sh
mkdir -p management
keytool -genkeypair -alias trafficjam -keyalg RSA -keysize 2048 \
  -storetype PKCS12 -keystore management/admin.p12 \
  -dname CN=localhost -ext SAN=dns:localhost,ip:127.0.0.1 -validity 365
keytool -exportcert -rfc -alias trafficjam -keystore management/admin.p12 -file management/admin.crt
keytool -importcert -alias trafficjam -file management/admin.crt -storetype PKCS12 -keystore management/trust.p12
```

Set the following environment variables on the coordinator (use actual strong secrets,
not the placeholders):

```sh
export TRAFFICJAM_ADMIN_PASSWORD='your-long-management-password'
export TRAFFICJAM_ADMIN_KEYSTORE=management/admin.p12
export TRAFFICJAM_ADMIN_KEYSTORE_PASSWORD='your-keystore-password'
```

Alternatively set ADMIN_PASSWORD, ADMIN_KEYSTORE and ADMIN_KEYSTORE_PASSWORD in the
coordinator properties file, protected from other users. The admin password is separate
from the agent registration token. Restart the coordinator to change it.

For the local Docker demo, use the overlay (the runtime UID 10001 must be able to read
the mounted key store; grant read access specifically to that UID):

```sh
docker compose -f compose.yaml -f compose.admin.yaml up --build -d
```

### Build and connect with the standalone TUI

```sh
./gradlew :admin:jar
java -Djavax.net.ssl.trustStore=management/trust.p12 \
     -jar admin/build/libs/trafficjam-admin.jar localhost 8080
```

If using a private CA, import the CA into the trust store instead of the leaf certificate.
Use the standard JVM trust store password property if required. The client verifies the
server certificate and hostname. The interactive password prompt does not echo.
The TUI is a standalone Java 21 JAR, also published as a GitHub Actions build artifact.

The menu exposes:
- Coordinator and node status, heartbeat age, active connections and per-node connection counts.
- Total data connections, successful backend connects, failures, and bytes in both directions.
- Runtime settings: least-connections or round-robin, connect timeout, heartbeat TTL, pause/resume.
- Drain or enable a node without interrupting its existing connections.

Runtime changes, drain flags, and counters are in-memory and reset on restart.
Node counters reset if a node expires or changes endpoint. The status REGISTERED means
the agent heartbeat is current, not that application health has been probed.
Connections already established continue during draining or pausing.

For scripts, use the same Java command with `--command stats`, `--command status`,
`--command settings`, `--command set algorithm round-robin`, or
`--command drain node-1`. Supply TRAFFICJAM_ADMIN_PASSWORD in the client environment
for non-interactive use; avoid placing secrets in command-line arguments.

Management reserves one 16-byte prefix when enabled. Nonmatching TCP clients retain all
their bytes. Server-first protocols may experience up to ADMIN_SNIFF_MS (default 200ms)
of initial delay. A client sending the reserved prefix is always treated as management.
Management sessions share the data-port connection limit, are capped at eight, and
have TLS/authentication and idle timeouts. Use a strong unique password and restrict
network access when feasible; this is not a separate management network.

Run the local integration test (JDK 21, Python 3 and curl required):

```sh
bash demo/test-admin.sh
```
