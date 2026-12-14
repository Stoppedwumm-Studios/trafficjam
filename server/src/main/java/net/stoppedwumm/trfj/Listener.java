package net.stoppedwumm.trfj;

import java.util.logging.*;
import java.lang.invoke.MethodHandles;
import java.net.*;
import net.stoppedwumm.trfj.shared.*;
import net.stoppedwumm.trfj.conf.ServerConfig;
import net.stoppedwumm.trfj.nodes.Node;

public class Listener {
    private static final Logger logger = Logger.getLogger(MethodHandles.lookup().lookupClass().getName());
    public static Socket[] queue = new Socket[ServerConfig.MAX_CONNECTIONS];
    public static Socket[] onHold = new Socket[ServerConfig.MAX_ON_HOLD_CONNECTIONS];
    public static Node[] nodes = new Node[ServerConfig.MAX_CONNECTIONS + ServerConfig.MAX_ON_HOLD_CONNECTIONS];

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
            var input = socket.getInputStream()
        ) {
            // ask id first
            output.write(Messages.Questions.WHAT_IS_YOUR_ID.name().getBytes());
            output.flush();
            byte[] buffer = new byte[1024];
            int bytesRead = input.read(buffer);
            String message = new String(buffer, 0, bytesRead);
            // process the id
            if (message.equals(Messages.Responses.MY_ID.name())) {
                // the client has an id, we can continue
                logger.info("Client has an ID, continuing");
            } else if (message.equals(Messages.Responses.IM_NEW.name())) {
                // the client does not have an id, we need to assign one
                logger.info("Client is new, assigning ID");
                output.write(Messages.Responses.ASSIGNED_ID.name().getBytes());
                output.flush();
            } else {
                // the client sent an unexpected response, disconnect
                logger.warning("Client sent unexpected response: " + message);
                output.write(Messages.Responses.ACTION_NOT_ALLOWED.name().getBytes());
                output.flush();
                return;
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