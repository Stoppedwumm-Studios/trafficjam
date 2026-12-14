package net.stoppedwumm.trfj;

import java.util.logging.*;
import java.lang.invoke.MethodHandles;
import java.net.*;

public class Listener {
    private static final Logger logger = Logger.getLogger(MethodHandles.lookup().lookupClass().getName());
    public static Socket[] queue = new Socket[10];

    public static void addToQueue(Socket socket) {
        for (int i = 0; i < queue.length; i++) {
            if (queue[i] == null) {
                queue[i] = socket;
                logger.info("Added socket to queue at position " + i);
                return;
            }
        }
        logger.warning("Queue is full, cannot add socket");
    }

    public static Socket pop() {
        for (int i = 0; i < queue.length; i++) {
            if (queue[i] != null) {
                Socket socket = queue[i];
                queue[i] = null;
                logger.info("Popped socket from queue at position " + i);
                return socket;
            }
        }
        logger.warning("Queue is empty, cannot pop socket");
        return null;
    }

    public static handle(Socket socket) {
        // Handle the socket connection
        logger.info("Handling socket connection");
        try (
            socket;
            var input = socket.getInputStream();
            var output = socket.getOutputStream();
        ) {
            // send placeholder message
            output.write("Hello from server!\n".getBytes());
            output.flush();
        } catch (Exception e) {
            logger.severe("Error handling socket connection: " + e.getMessage());
        }
    }

    public static void mainThread() {
        while (true) {
            Socket socket = pop();
            if (socket != null) {
                // Handle the socket connection
                logger.info("Handling socket connection");
                // Add your socket handling logic here
            } else {
                try {
                    Thread.sleep(100); // Sleep for a short time before checking the queue again
                } catch (InterruptedException e) {
                    logger.severe("Listener thread interrupted: " + e.getMessage());
                }
            }
        }
    }
}