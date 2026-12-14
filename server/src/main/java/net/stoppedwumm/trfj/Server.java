package net.stoppedwumm.trfj;

import java.util.List;
import java.util.logging.*;
import java.lang.invoke.MethodHandles;
import java.net.*;

public class Server {
    private static final Logger logger = Logger.getLogger(MethodHandles.lookup().lookupClass().getName());
    public static ServerSocket serverSocket;
    public static void main(String[] args) {
        int port = 8080;
        try {
            serverSocket = new ServerSocket(port);
            // start a new thread to listen for incoming connections
            new Thread(() -> {
                while (true) {
                    try {
                        Socket socket = serverSocket.accept();
                        logger.info("Accepted connection from " + socket.getInetAddress());
                        // add the socket to the queue
                        Listener.addToQueue(socket);
                    } catch (Exception e) {
                        logger.severe("Failed to accept connection: " + e.getMessage());
                    }
                }
            }).start();
            Listener.mainThread();
        } catch (Exception e) {
            logger.severe("Failed to create server socket on port " + port + ": " + e.getMessage());
            return;
        }
        logger.info("hi!");
        return;
    }
}