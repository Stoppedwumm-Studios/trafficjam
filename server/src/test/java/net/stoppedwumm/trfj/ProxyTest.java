package net.stoppedwumm.trfj;

import org.junit.jupiter.api.Test;
import java.io.*;
import java.net.*;
import java.time.Duration;
import java.util.Set;
import java.util.concurrent.*;
import net.stoppedwumm.trfj.nodes.NodeRegistry;
import net.stoppedwumm.trfj.shared.Registration;
import static org.junit.jupiter.api.Assertions.*;

class ProxyTest {
    @Test
    void registryBalancesAndExpires() throws Exception {
        var registry = new NodeRegistry(Duration.ofMillis(200), Duration.ofSeconds(2));
        registry.register("a", new InetSocketAddress("127.0.0.1", 1234));
        registry.register("b", new InetSocketAddress("127.0.0.1", 1235));
        var a = registry.acquire(Set.of());
        var b = registry.acquire(Set.of());
        assertNotNull(a);
        assertNotNull(b);
        assertNotEquals(a.id(), b.id());
        registry.release(a, true);
        registry.release(b, false);
        assertEquals(b.id(), registry.acquire(Set.of()).id());
        Thread.sleep(250);
        assertEquals(0, registry.size());
    }

    @Test
    void registrationRoundTripAndAuthentication() throws Exception {
        var data = new ByteArrayOutputStream();
        var registration = new Registration("node1", Registration.AddressMode.PUBLIC, "", 8081);
        registration.write(new DataOutputStream(data), "a-strong-test-token");
        assertEquals(registration, Registration.read(new DataInputStream(
                new ByteArrayInputStream(data.toByteArray())), "a-strong-test-token"));
        assertThrows(IOException.class, () -> Registration.read(new DataInputStream(
                new ByteArrayInputStream(data.toByteArray())), "wrong-token"));
        assertEquals(8081, registration.endpoint(InetAddress.getLoopbackAddress()).getPort());
    }

    @Test
    void forwardsBinaryBothWaysWithHalfCloseAndFailover() throws Exception {
        byte[] request = {0, 1, 2, (byte) 255};
        byte[] response = {9, 0, (byte) 128};
        var loopback = InetAddress.getLoopbackAddress();
        try (var backend = new ServerSocket(0, 10, loopback);
             var frontend = new ServerSocket(0, 10, loopback);
             var unavailable = new ServerSocket(0, 10, loopback)) {
            int deadPort = unavailable.getLocalPort();
            unavailable.close();
            var registry = new NodeRegistry(Duration.ofSeconds(20), Duration.ofSeconds(2));
            registry.register("dead", new InetSocketAddress(loopback, deadPort));
            registry.register("good", new InetSocketAddress(loopback, backend.getLocalPort()));
            var listener = new Listener(registry, 500);
            var worker = new FutureTask<Void>(() -> {
                try (Socket connection = backend.accept()) {
                    connection.setSoTimeout(3000);
                    assertArrayEquals(request, connection.getInputStream().readAllBytes());
                    connection.getOutputStream().write(response);
                    connection.shutdownOutput();
                }
                return null;
            });
            var proxy = new FutureTask<Void>(() -> {
                listener.handle(frontend.accept());
                return null;
            });
            Thread.startVirtualThread(worker);
            Thread.startVirtualThread(proxy);
            try (var client = new Socket(loopback, frontend.getLocalPort())) {
                client.setSoTimeout(3000);
                client.getOutputStream().write(request);
                client.shutdownOutput();
                assertArrayEquals(response, client.getInputStream().readAllBytes());
            }
            worker.get(5, TimeUnit.SECONDS);
            proxy.get(5, TimeUnit.SECONDS);
        }
    }
}
