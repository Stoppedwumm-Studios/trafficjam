package net.stoppedwumm.trfj.shared;

import java.io.*;
import java.net.Socket;
import java.util.function.LongConsumer;

/** Full duplex forwarding, including half-closes and successful-write counters. */
public final class TcpRelay {
    private TcpRelay() {}

    public static void relay(Socket client, Socket backend) {
        relay(client, backend, new byte[0], n -> {}, n -> {});
    }

    public static void relay(Socket client, Socket backend, byte[] prefix,
                             LongConsumer upstream, LongConsumer downstream) {
        Thread reverse = Thread.startVirtualThread(() -> pump(backend, client, new byte[0], downstream));
        try {
            pump(client, backend, prefix, upstream);
            reverse.join();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } finally {
            close(client);
            close(backend);
        }
    }

    private static void pump(Socket source, Socket destination, byte[] prefix, LongConsumer count) {
        try {
            var out = destination.getOutputStream();
            if (prefix.length != 0) {
                out.write(prefix);
                count.accept(prefix.length);
            }
            var in = source.getInputStream();
            byte[] buffer = new byte[16384];
            int n;
            while ((n = in.read(buffer)) != -1) {
                out.write(buffer, 0, n);
                count.accept(n);
            }
            destination.shutdownOutput();
        } catch (IOException e) {
            close(source);
            close(destination);
        }
    }

    private static void close(Socket socket) {
        try { socket.close(); } catch (IOException ignored) {}
    }
}
