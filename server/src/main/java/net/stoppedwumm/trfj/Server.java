package net.stoppedwumm.trfj;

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
        } catch (Exception e) {
            logger.severe("Failed to create server socket on port " + port + ": " + e.getMessage());
            return;
        }
        logger.info("hi!");
        return;
    }
}