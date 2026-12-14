# TrafficJam HTTP demo

Run from the repository root with Docker Engine and Docker Compose v2.

```sh
docker compose up --build -d
docker compose run --rm smoke
```

The smoke container waits up to 60 seconds for all three registered nodes.
It checks 24 HTTP GETs across distinct TCP connections, exact binary POST echo
(256 KiB), and two HTTP requests on the same persistent TCP connection.
Any failed check exits nonzero.

## Manual test

```sh
curl -i http://localhost:8080/
for i in $(seq 1 9); do curl -s http://localhost:8080/; echo; done
curl -i -d 'hello trafficjam' http://localhost:8080/echo
docker compose logs coordinator agent-1 agent-2 agent-3
```

Each JSON response identifies its node, and the X-Backend response header
identifies the node for both GET and POST. POST echoes the request body.

## Failover and recovery

```sh
docker compose stop agent-2 backend-2
EXPECTED_NODES=node-1,node-3 docker compose run --rm smoke
docker compose up -d backend-2 agent-2
docker compose run --rm smoke
```

The coordinator should still serve new connections through the two surviving
nodes while node 2 is down, then distribute connections to all three again.
A connection already attached to a stopped node cannot be recovered.

## Topology

Each agent shares its backend's network namespace and automatically advertises
that interface's IP address and port 8081. The coordinator's port 8080 is
published to loopback only; control port 9090 and backend ports remain on the
Compose network. The smoke client connects only to the coordinator.

To change the published port: `TRAFFICJAM_HTTP_PORT=18080 docker compose up -d`.
The smoke container continues using internal port 8080.

This is a development-only environment. The shared token is intentionally
public and control TLS is disabled. Do not deploy it as-is to the internet.
The Dockerfile compiles the dependency-free Java 21 production sources
directly with javac; use Gradle separately for the JUnit tests.

Cleanup:

```sh
docker compose down --remove-orphans
```
