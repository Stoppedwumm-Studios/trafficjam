package net.stoppedwumm.trfj.shared;

import java.io.IOException;
import java.net.Socket;

/** Full duplex byte forwarding, preserving TCP half-closes. */
public final class TcpRelay {
    private TcpRelay() {}

    public static void relay(Socket client, Socket backend) {
        Thread reverse = Thread.startVirtualThread(() -> pump(backend, client));
        try {
            pump(client, backend);
            reverse.join();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } finally {
            close(client);
            close(backend);
        }
    }

    private static void pump(Socket source, Socket destination) {
        try {
            source.getInputStream().transferTo(destination.getOutputStream());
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
