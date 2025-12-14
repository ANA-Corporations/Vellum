import java.io.*;
import java.net.*;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public class ClientHandler extends Thread {
    private Socket cSocket;
    private Socket fSocket;
    private String username;
    private boolean forceRemoved = false;
    private DataInputStream chatInput;
    private DataOutputStream chatOutput;
    private DataInputStream fileInput;
    private DataOutputStream fileOutput;

    // Thread-safe map of all connected clients
    public static Map<String, ClientHandler> clients = new ConcurrentHashMap<>();

    public ClientHandler(Socket socket, Socket fSocket) throws IOException {
        this.cSocket = socket;
        this.fSocket = fSocket;
        chatInput = new DataInputStream(cSocket.getInputStream());
        chatOutput = new DataOutputStream(cSocket.getOutputStream());
        fileInput = new DataInputStream(fSocket.getInputStream());
        fileOutput = new DataOutputStream(fSocket.getOutputStream());
    }

    @Override
    public void run() {
        try {
            // --- 1. AUTHENTICATION PHASE ---
            boolean isAuthenticated = false;

            while (!isAuthenticated) {
                // Read the first packet. Expected: "AUTH|TYPE|USER|PASS"
                String request = chatInput.readUTF();

                if (request.startsWith("AUTH|")) {
                    String[] parts = request.split("\\|");
                    if (parts.length < 4) continue; // Basic validation

                    String type = parts[1];
                    String user = parts[2];
                    String pass = parts[3];

                    if (type.equals("LOGIN")) {
                        // Allow "Server" bypass OR check Database
                        if (user.equalsIgnoreCase("Server") || DatabaseManager.loginUser(user, pass)) {

                            boolean isOnline = false;
                            synchronized (clients) { if (clients.containsKey(user)) isOnline = true; }

                            if (isOnline) {
                                chatOutput.writeUTF("AUTH_FAIL|User is already logged in.");
                            } else {
                                this.username = user;
                                isAuthenticated = true;
                                chatOutput.writeUTF("LOGIN_SUCCESS|" + username);

                                // --- THE DELAY FIX ---
                                // Wait 500ms to give Client time to load the Chat Window
                                try {
                                    Thread.sleep(1000);
                                } catch (InterruptedException e) {
                                }

                                // --- NOW SEND DATA ---

                                // 1. Add to Map & Broadcast
                                synchronized (clients) {
                                    clients.put(username, this);
                                }
                                //new
                                //broadcastSystem("USER_JOIN:" + username);

                                //broadcastSystem("USER_JOIN:" + username);

                                // 2. Send User List
                                StringBuilder sentence = new StringBuilder("USER_LIST:");
                                for (String u : clients.keySet()) sentence.append(u).append(",");
                                chatOutput.writeUTF("SYSTEM|Server| |" + sentence.toString());

                                // 3. Send ALL Chat History (Global + Private)
                                List<String> history = DatabaseManager.getAllHistory(username);
                                if (!this.username.equalsIgnoreCase("Server")) {
                                    for (String histMsg : history) {
                                        chatOutput.writeUTF(histMsg);
                                    }
                                    //new
                                }
                                List<String> aiHistory = DatabaseManager.getAIHistory(username);
                                for (String aiMsg : aiHistory) {
                                    chatOutput.writeUTF(aiMsg);
                                }
                            }
                        } else {
                            chatOutput.writeUTF("AUTH_FAIL|Invalid Username or Password.");
                        }
                    }
                    else if (type.equals("REGISTER")) {
                        // Try to Register in DB
                        if (DatabaseManager.registerUser(user, pass)) {
                            chatOutput.writeUTF("REG_SUCCESS");
                        } else {
                            chatOutput.writeUTF("AUTH_FAIL|Username already taken.");
                        }
                    }
                }
            }

                // Notify others
            // --- 2. ONLINE PHASE ---

            // 1. Add to Map FIRST
            synchronized (clients) {
                clients.put(username, this);
            }

            // Debug Print (So we know it happened)
           // System.out.println("DEBUG: User '" + username + "' added to map. Total users: " + clients.size());

            // 2. Notify everyone (including the new user)
            broadcastSystem("USER_JOIN:" + username);

            // 3. Generate User List
            StringBuilder sentence = new StringBuilder("USER_LIST:");
            for (String user : clients.keySet()) { // Use keySet() for safety
                sentence.append(user).append(",");
            }

            // 4. Send the list to the user who just logged in
            chatOutput.writeUTF("SYSTEM|Server| |" + sentence.toString());

            // Start File Thread
            new Thread(this::handleFileStream).start();


            // --- 3. MESSAGE LOOP ---
            while (true) {
                // ... inside while(true) loop ...

                String message = chatInput.readUTF();
                String time = LocalTime.now().format(DateTimeFormatter.ofPattern("hh:mm a"));

                if (message.contains("/")) {
                    if (username.equals("Server")) ServerCommands(message);
                    else clientCommands(message);
                }
                else {
                    // Protocol: "RECIPIENT:MESSAGE"
                    String recipient = "Global";
                    String msgBody = message;

                    if (message.contains(":")) {
                        String[] splitMessage = message.split(":", 2);
                        if (splitMessage.length > 1) {
                            recipient = splitMessage[0];
                            msgBody = splitMessage[1];
                        }
                    }

                    // --- LOGIC SPLIT: AI vs HUMAN ---

                    if (recipient.equalsIgnoreCase("Vellum AI")) {
                        // === PATH A: AI CHAT ===

                        // 1. Save User Question & Get ID
                        long questionId = DatabaseManager.saveAIMessage(username, msgBody, true);

                        // 2. Send Sync ID AND TIME back to User (The Fix)
                        chatOutput.writeUTF("MSG_SYNC|" + questionId + "|" + time);

                        // 3. Ask AI
                        String aiResponse = OllamaService.askAI(username, msgBody);

                        // 4. Save AI Answer & Capture the ID
                        long aiResponseId = DatabaseManager.saveAIMessage(username, aiResponse, false);

                        // 5. Send Answer to User (NEW FORMAT: Includes ID)
                        chatOutput.writeUTF("PRIVATE|" + aiResponseId + "|Vellum AI|" + time + "|" + aiResponse);

                    } else {
                        // === PATH B: HUMAN CHAT (Global / Private) ===

                        // 1. Save to DB & Get ID
                        long realId = DatabaseManager.saveMessage(username, recipient, msgBody);

                        // 2. Send Sync ID (Keep this)
                        chatOutput.writeUTF("MSG_SYNC|" + realId + "|" + time);

                        // 3. Broadcast (UPDATE THIS PART)
                        if (recipient.equalsIgnoreCase("Global")) {
                            // ADD realId to the packet
                            broadcastRaw("GLOBAL|" + realId + "|" + username + "|" + time + "|" + msgBody);
                        } else {
                            // ADD realId to the packet
                            privateMessageRaw(recipient, "PRIVATE|" + realId + "|" + username + "|" + time + "|" + msgBody);
                        }
                    }
                }
            }
        } catch (IOException e) {
            // Socket closed or user disconnected
        } finally {
            closeEverything();
        }
    }

    // --- HELPERS ---

    private void closeEverything() {
        synchronized (clients) {
            if (!forceRemoved && username != null && clients.containsKey(username)) {
                clients.remove(username);
                broadcastSystem("USER_LEFT:" + username);
            }
        }
        try {
            if (cSocket != null) cSocket.close();
            if (fSocket != null) fSocket.close();
        } catch (IOException ignored) {}
    }

    private void broadcastSystem(String msg) {
        broadcastRaw("SYSTEM|Server| |" + msg);
    }

    private void broadcastRaw(String rawMsg) {
        synchronized (clients) {
            for (ClientHandler client : clients.values()) {
                try {
                    // Don't echo back to sender
                    if (client != null && !client.cSocket.isClosed() && !client.username.equals(this.username)) {
                        client.chatOutput.writeUTF(rawMsg);
                    }
                } catch (IOException e) {}
            }
        }
    }

    private void privateMessageRaw(String recipient, String rawMsg) {
        synchronized (clients) {
            ClientHandler client = null;
            // Case-insensitive lookup
            for (String key : clients.keySet()) {
                if (key.equalsIgnoreCase(recipient)) { client = clients.get(key); break; }
            }
            try {
                if (client != null) client.chatOutput.writeUTF(rawMsg);
            } catch (IOException e) {}
        }
    }

    private void handleFileStream() {
        try {
            while (true) {
                // 1. Read Header
                String header = fileInput.readUTF();
                long size = fileInput.readLong();

                System.out.println("DEBUG: Receiving file header: " + header); // DEBUG PRINT

                String[] parts = header.split("\\|");

                if (parts.length < 2) {
                    System.err.println("ERROR: Invalid header format received. Skipping.");
                    // We have to skip the file data to get back in sync,
                    // but since we don't trust the header, we might not trust 'size' either.
                    // Ideally, discard 'size' bytes or disconnect.
                    // For now, let's just continue and hope the stream realigns
                    try {
                        long skipped = 0;
                        while(skipped < size) {
                            skipped += fileInput.skip(size - skipped);
                        }
                    } catch (IOException e) {
                        break; // Stream is dead
                    }
                    continue;
                }
                String recipient = parts[0];
                String fileName = parts[1];

                String uniqueName = "SERVER_TEMP_" + java.util.UUID.randomUUID() + "_" + fileName;
                File tempFile = new File(uniqueName);

                // 2. Receive File
                FileHandler.receiveFile(tempFile.getAbsolutePath(), fileInput, size, null);
                System.out.println("DEBUG: File received on server. Size: " + tempFile.length()); // DEBUG PRINT

                // --- SAFE DATABASE LOGGING ---
                // --- SAFE DATABASE LOGGING ---
                try {
                    System.out.println("DEBUG: Attempting to save log to DB...");

                    // 1. Save a text notification so it appears in the chat history
                    // (REMOVE the ', true' at the end)
                    DatabaseManager.saveMessage(username, recipient, "File sent: " + fileName);

                    // 2. Save the file metadata to the new 6th table
                    // (This tracks the file size and name properly)
                    DatabaseManager.saveFileTransfer(username, recipient, fileName, size);

                    System.out.println("DEBUG: Log saved!");
                } catch (Exception e) {
                    System.err.println("DEBUG ERROR: Database save failed, but continuing file transfer.");
                    e.printStackTrace();
                }
// -----------------------------
                // -----------------------------

                // 3. Forward to Recipient
                System.out.println("DEBUG: Forwarding to " + recipient); // DEBUG PRINT
                try {

                if (recipient.equalsIgnoreCase("Global")) {
                    for (String user : clients.keySet()) {
                        if (!user.equals(username)) {
                            clients.get(user).sendFileToClient(username, fileName, tempFile);
                        }
                    }
                } else if (clients.containsKey(recipient)) {
                    clients.get(recipient).sendFileToClient(username, fileName, tempFile);
                }
                }
                finally {
                    if (tempFile != null && tempFile.exists()) tempFile.delete();
                }

                System.out.println("DEBUG: Cycle complete."); // DEBUG PRINT
            }
        } catch (SocketException | EOFException e) {
            System.out.println("DEBUG: File system stopped for " + username + " (Disconnect)");

        }catch (IOException e) {
            System.err.println("Error in file stream: " + e.getMessage());
        }

    }


    private void clientCommands(String command) throws IOException {
        if (command.equalsIgnoreCase("/bye")) {
            cSocket.close();
            fSocket.close();
        }
        else if (command.equalsIgnoreCase("/list")) {
            StringBuilder sentence = new StringBuilder("USER_LIST:");
            for (String user : clients.keySet()) {
                sentence.append(user).append(",");
            }
            chatOutput.writeUTF("SYSTEM|Server| |" + sentence.toString());
        }
        // --- NEW COMMAND: DELETE FOR ME ---//new
        // --- NEW COMMAND: DELETE FOR ME (UPDATED) ---
        else if (command.startsWith("/deleteMe")) {
            try {
                String[] parts = command.split(" ");
                long msgId = Long.parseLong(parts[1]);

                String type = (parts.length > 2) ? parts[2] : "REGULAR";

                // Call the updated Database method
                DatabaseManager.deleteMessageForMe(this.username, msgId, type);

            } catch (Exception e) { e.printStackTrace(); }
        }
        // --- NEW COMMAND: DELETE FOR EVERYONE ---
        // Inside ClientHandler.java -> clientCommands(...)

        else if (command.startsWith("/deleteAll")) {
            try {
                long msgId = Long.parseLong(command.split(" ")[1]);

                // 1. Delete in Database
                String result = DatabaseManager.deleteMessageForEveryone(this.username, msgId);

                if (result.equals("SUCCESS")) {
                    // 2. BROADCAST REVOKE TO EVERYONE (The Fix)
                    // We send "REVOKE|123" to ALL connected users.
                    // Why all? Because we don't know exactly who has the message loaded.
                    // It is safer and simpler to tell everyone "If you have message #123, hide it."

                    String revokePacket = "REVOKE|" + msgId;

                    synchronized (clients) {
                        for (ClientHandler client : clients.values()) {
                            try {
                                // Send to everyone (Receiver AND Sender)
                                // Even though Sender already hid it locally, this ensures sync.
                                client.chatOutput.writeUTF(revokePacket);
                            } catch (IOException e) {
                                // Ignore disconnected clients
                            }
                        }
                    }
                } else {
                    chatOutput.writeUTF("SYSTEM|Server| |" + result);
                }
            } catch (Exception e) { e.printStackTrace(); }
        }
        // --- NEW COMMAND: CLEAR CHAT ---
        else if (command.startsWith("/clearChat")) {
            try {
                String otherUser = command.split(" ", 2)[1];
                if (otherUser.equals("Vellum AI")) {
                    DatabaseManager.clearAIHistory(this.username);
                    chatOutput.writeUTF("SYSTEM|Server| |AI Memory Wiped.");
                } else {
                    DatabaseManager.clearChat(this.username, otherUser);
                    chatOutput.writeUTF("SYSTEM|Server| |Chat cleared.");
                }
            } catch (Exception e) { e.printStackTrace(); }
        }
        else {
            chatOutput.writeUTF("SYSTEM|Server| |Invalid Command");
        }
    }

    private void ServerCommands(String command) throws IOException {
        if (command.contains("/remove")) {
            String user = command.split(" ", 2)[1];
            for (ClientHandler u : clients.values()) {
                if (user.equalsIgnoreCase(u.username)) {
                    u.chatOutput.writeUTF("SYSTEM|Server| |Removed by Admin.");
                    u.forceRemoved = true;
                    clients.remove(u.username);
                    broadcastSystem("USER_LEFT:" + u.username);
                    u.cSocket.close();
                    u.fSocket.close();
                    break;
                }
            }
        }
    }

    public synchronized void sendFileToClient(String senderName, String fileName, File file) {
        try {
            this.fileOutput.writeUTF(senderName + "|" + fileName);
            this.fileOutput.writeLong(file.length());
            FileHandler.sendFile(file, this.fileOutput,null);
            this.fileOutput.flush();
        } catch (IOException e) {
            System.err.println("Error sending file to client: " + e.getMessage());
        }
    }
}