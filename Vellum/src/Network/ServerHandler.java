import java.io.*;
import java.net.*;

public class ServerHandler extends Thread {
    private String serverAddress;
    private int cPort;
    private int fPort;

    public ServerHandler(String serverAddress, int cPort, int fPort) {
        this.serverAddress = serverAddress;
        this.cPort = cPort;
        this.fPort = fPort;
    }

    @Override
    public void run() {
        try (Socket chatSocket = new Socket(serverAddress, cPort);
             Socket fileSocket = new Socket(serverAddress, fPort);
             DataInputStream chatInput = new DataInputStream(chatSocket.getInputStream());
             DataOutputStream chatOutput = new DataOutputStream(chatSocket.getOutputStream());
             DataInputStream fileInput = new DataInputStream(fileSocket.getInputStream());
             DataOutputStream fileOutput = new DataOutputStream(fileSocket.getOutputStream());
             BufferedReader systemInput = new BufferedReader(new InputStreamReader(System.in))) {

            // --- 1. PERFORM AUTO-LOGIN ---
            // Send the new Protocol Command: AUTH | TYPE | USERNAME | PASSWORD
            // We use "root" as a dummy password since ClientHandler now bypasses DB for "Server"
            chatOutput.writeUTF("AUTH|LOGIN|Server|root");
            chatOutput.flush();

            // --- 2. START LISTENING THREADS ---
            // Thread to print incoming messages
            new Thread(() -> {
                try {
                    while (true) {
                        String message = chatInput.readUTF();
                        // REMOVED THE FILTER so you can see "LOGIN_SUCCESS"
                        System.out.println(message);
                    }
                } catch (IOException ignored) {
                    System.out.println("[Server Disconnected]");
                }
            }).start();

            // Thread to ignore incoming files (Server doesn't need to download files sent to Global)
            new Thread(() -> {
                try {
                    while (true) {
                        String fileHeader = fileInput.readUTF();
                        long size = fileInput.readLong();
                        // Skip the file data to keep the stream in sync
                        FileHandler.receiveFile("SERVER_JUNK", fileInput, size, null);
                        new File("SERVER_JUNK").delete();
                    }
                } catch (IOException ignored) {}
            }).start();

            // --- 3. SENDING LOOP ---
            // Allow admin to type messages
            String message;
            while ((message = systemInput.readLine()) != null) {
                // If message is a command, send as is.
                // If it's chat, follow protocol: "Global:Message" or "User:Message"
                if (message.isEmpty()) {
                    System.out.println("Ignoring empty command/message.");
                    continue;
                }

                if (message.startsWith("/")) {
                    chatOutput.writeUTF(message);
                } else {
                    // Default to Global chat if no recipient specified
                    if (!message.contains(":")) {
                        chatOutput.writeUTF("Global:" + message);
                    } else {
                        chatOutput.writeUTF(message);
                    }
                }
                chatOutput.flush();
            }

        } catch (IOException e) {
            e.printStackTrace();
        }
    }
}