"""End-to-end tests through the coordinator only; exits nonzero on failure."""
import collections
import http.client
import json
import os
import time

HOST = os.getenv("PROXY_HOST", "127.0.0.1")
PORT = int(os.getenv("PROXY_PORT", "8080"))
EXPECTED = set(os.getenv("EXPECTED_NODES", "node-1,node-2,node-3").split(","))


def require(condition, message):
    if not condition:
        raise AssertionError(message)


def connect():
    return http.client.HTTPConnection(HOST, PORT, timeout=3)


def get(connection, path, close=True):
    headers = {"Connection": "close"} if close else {}
    connection.request("GET", path, headers=headers)
    response = connection.getresponse()
    node = response.getheader("X-Backend")
    body = json.loads(response.read())
    require(response.status == 200, f"GET returned {response.status}")
    require(node == body["node"], "Backend header and body disagree")
    require(body["path"] == path and body["method"] == "GET", "Request changed in transit")
    return node


def fresh_get(path):
    connection = connect()
    try:
        return get(connection, path)
    finally:
        connection.close()


def wait_for_nodes():
    deadline = time.monotonic() + 60
    seen = set()
    while time.monotonic() < deadline:
        try:
            seen.add(fresh_get("/ready"))
        except (OSError, http.client.HTTPException):
            time.sleep(0.25)
            continue
        require(seen <= EXPECTED, f"Unexpected backends: {seen - EXPECTED}")
        if seen == EXPECTED:
            return
        time.sleep(0.1)
    raise AssertionError(f"Expected {EXPECTED}, reached only {seen}")


def test_distribution():
    counts = collections.Counter()
    for i in range(24):
        node = fresh_get(f"/demo?request={i}")
        counts[node] += 1
        print(f"GET {i + 1:02d}: {node}")
    require(set(counts) == EXPECTED, f"Incorrect distribution: {counts}")
    # Do not assert exact counts; the proxy balances active TCP connections,
    # and socket teardown can overlap the next request.
    print("Distribution:", dict(sorted(counts.items())))


def test_binary_echo():
    payload = bytes(range(256)) * 1024
    connection = connect()
    try:
        connection.request("POST", "/echo", body=payload, headers={
            "Content-Type": "application/octet-stream", "Connection": "close",
        })
        response = connection.getresponse()
        node = response.getheader("X-Backend")
        body = response.read()
        require(response.status == 200 and node in EXPECTED, "POST failed")
        require(body == payload, "Binary payload changed in transit")
        print(f"Binary POST: {len(body)} bytes echoed exactly by {node}")
    finally:
        connection.close()


def test_keepalive():
    connection = connect()
    try:
        first = get(connection, "/keepalive/1", close=False)
        original_socket = connection.sock
        require(original_socket is not None, "Backend closed keep-alive connection")
        second = get(connection, "/keepalive/2", close=False)
        require(connection.sock is original_socket, "Client reconnected")
        require(first == second and first in EXPECTED, "TCP connection switched backend")
        print(f"HTTP keep-alive: both requests stayed on {first}")
    finally:
        connection.close()


if __name__ == "__main__":
    wait_for_nodes()
    test_distribution()
    test_binary_echo()
    test_keepalive()
    print("PASS: HTTP forwarding, distribution, binary echo and connection affinity")
