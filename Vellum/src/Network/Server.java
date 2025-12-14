import java.io.*;
import java.net.*;
import java.sql.SQLException;

public class Server {
    public static void main(String[] args){
        final String IP = "127.0.0.1";
        final int chatPort = 19239;
        final int filePort = 5000;

        // Scenario 1: Agar ye device SERVER hai
        NetworkDiscoveryManager.startServer();
        System.out.println("Discovery Service Started...");

        // --- 1. INITIALIZE DATABASE ---
        System.out.println("------------------------------------------------");
        System.out.println("Initializing Vellum Server...");
        try {
            // CHANGED: Call initialize() instead of testConnection()
            // This will CREATE the database if it is missing.
            DatabaseManager.initialize();
            System.out.println("✅ Database Initialization: SUCCESS");
        } catch (SQLException e) {
            System.err.println("❌ Database Initialization: FAILED");
            System.err.println("   Reason: " + e.getMessage());
            System.exit(1);
        }

        // --- 2. START NETWORK SERVICES ---
        try(ServerSocket chatSocket = new ServerSocket(chatPort);
            ServerSocket fileSocket = new ServerSocket(filePort)){

            System.out.println("✅ Chat Server started on port: " + chatPort);
            System.out.println("✅ File Server started on port: " + filePort);
            System.out.println("------------------------------------------------");

            new ServerHandler(IP, chatPort, filePort).start();

            while(true){
                Socket cSocket = chatSocket.accept();
                Socket fSocket = fileSocket.accept();
                new ClientHandler(cSocket, fSocket).start();
            }
        }
        catch (IOException e){
            e.printStackTrace();
        }
    }
}