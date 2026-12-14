package net.stoppedwumm.trfj;

import java.util.logging.*;
import java.lang.invoke.MethodHandles;
import java.net.*;
import net.stoppedwumm.trfj.shared.*;

public class Listener {
    private static final Logger logger = Logger.getLogger(MethodHandles.lookup().lookupClass().getName());
    public static Socket[] queue = new Socket[10];
    public static Socket[] onHold = new Socket[100];

    public static void addToQueue(Socket socket) {
        for (int i = 0; i < queue.length; i++) {
            if (queue[i] == null) {
                queue[i] = socket;
                logger.info("Added socket to queue at position " + i);
                return;
            }
        }
        logger.warning("Queue is full, cannot add socket");
        // quickly respond to the socket to try later
        try (
            socket;
            var output = socket.getOutputStream();
        ) {
            output.write(Messages.Responses.BUSY.name().getBytes());
            output.flush();
        } catch (Exception e) {
            logger.severe("Error responding to socket: " + e.getMessage());
        }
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

    public static void handle(Socket socket) {
        // Handle the socket connection
        logger.info("Handling socket connection");
        try (
            socket;
            var output = socket.getOutputStream();
        ) {
            // wait for HI message from the client
            byte[] buffer = new byte[1024];
            int bytesRead = socket.getInputStream().read(buffer);
            String message = new String(buffer, 0, bytesRead);
            if (message.equals(Messages.Questions.HI.name())) {
                logger.info("Received HI message from client");
                output.write(Messages.Responses.GDAY.name().getBytes());
                output.flush();
            } else {
                logger.warning("Received unexpected message from client: " + message);
                output.write(Messages.Responses.ACTION_NOT_ALLOWED.name().getBytes());
                output.flush();
            }
        } catch (Exception e) {
            logger.severe("Error handling socket connection: " + e.getMessage());
        }
    }

    public static void mainThread() {
        while (true) {
            Socket socket = pop();
            if (socket != null) {
                // Handle the socket connection
                handle(socket);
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