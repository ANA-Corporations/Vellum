import java.io.*;
import java.net.*;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
/**
 * Handles the complete lifecycle of a single client connection on the server.
 * <p>
 * This class runs as a separate thread for every connected user and manages:
 * <ul>
 * <li><b>Authentication:</b> Handles Login and Registration requests.</li>
 * <li><b>Session Management:</b> Maintains the user's online status in the static {@code clients} map.</li>
 * <li><b>Message Routing:</b> Directs messages to their specific destination:
 * <ul>
 * <li><i>Global/Private Chat:</i> Routes standard messages to other connected clients.</li>
 * <li><i>AI Chat:</i> Intercepts messages sent to "Vellum AI", queries the {@code OllamaService}, and returns the response.</li>
 * </ul>
 * </li>
 * <li><b>File Relay:</b> Receives files from the sender, buffers them temporarily, and forwards them to the recipient(s).</li>
 * <li><b>Command Processing:</b> Executes user commands like message deletion (`/deleteMe`, `/deleteAll`) and chat clearing.</li>
 * </ul>
 */
public class  ClientHandler extends Thread {
    private final Socket cSocket;
    private final Socket fSocket;
    private String username;
    private boolean forceRemoved = false;
    private final DataInputStream chatInput;
    private final DataOutputStream chatOutput;
    private final DataInputStream fileInput;
    private final DataOutputStream fileOutput;

    // Thread-safe map of all connected clients
    public static Map<String, ClientHandler> clients = new ConcurrentHashMap<>();
    /**
     * Initializes the client handler with dedicated sockets for Chat and File transfer.
     *
     * @param cSocket  The main socket used for text communication and commands.
     * @param fSocket The secondary socket used exclusively for binary file transmission.
     * @throws IOException If input/output streams cannot be created.
     */
    public ClientHandler(Socket cSocket, Socket fSocket) throws IOException {
        this.cSocket = cSocket;
        this.fSocket = fSocket;
        chatInput = new DataInputStream(cSocket.getInputStream());
        chatOutput = new DataOutputStream(cSocket.getOutputStream());
        fileInput = new DataInputStream(fSocket.getInputStream());
        fileOutput = new DataOutputStream(fSocket.getOutputStream());
    }
    /**
     * The main execution loop of the client session.
     * <p>
     * This method follows a strict three-phase lifecycle:
     * <ol>
     * <li><b>Authentication Phase:</b> Loops until the user provides valid credentials (Login/Register).
     * Upon success, it loads chat history (both Human and AI) and notifies the client.</li>
     *
     * <li><b>Online Setup:</b> Registers the user in the global {@code clients} map and broadcasts their arrival.</li>
     *
     * <li><b>Message Processing Loop:</b> Continuously listens for incoming packets.
     * Logic is split based on the recipient:
     * <ul>
     * <li><i>Commands:</i> Intercepts messages starting with {@code /}.</li>
     * <li><i>AI Requests:</i> If recipient is "Vellum AI", the server queries the AI service and
     * sends back the answer without broadcasting to other users.</li>
     * <li><i>Human Chat:</i> Saves the message to the database, generates a Sync ID,
     * and routes the packet to the target user (or Global).</li>
     * </ul>
     * </li>
     * </ol>
     */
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
            // --- 2. ONLINE PHASE ---

            // 1. Add to Map FIRST
            synchronized (clients) {
                clients.put(username, this);
            }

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

                        // 2. Send Sync ID AND TIME back to User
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

                        // 2. Send Sync ID
                        chatOutput.writeUTF("MSG_SYNC|" + realId + "|" + time);

                        // 3. Broadcast
                        if (recipient.equalsIgnoreCase("Global")) {
                            // ADD realId to the packet
                            broadcastRaw("GLOBAL|" + realId + "|" + username + "|" + time + "|" + msgBody);
                        } else {
                            // ADD realId to the packet
                            if (!(username.equalsIgnoreCase(recipient))){
                                privateMessageRaw(recipient, "PRIVATE|" + realId + "|" + username + "|" + time + "|" + msgBody);
                            }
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
    /**
     * A dedicated background task that handles incoming file uploads from this client.
     * <p>
     * <b>Workflow:</b>
     * <ol>
     * <li>Reads the File Header (Recipient | Filename).</li>
     * <li>Streams the file data to a temporary server-side file ({@code SERVER_TEMP_...}).</li>
     * <li>Logs the transfer in the Database (Message log + File Metadata log).</li>
     * <li>Forwards the temporary file to the intended recipient(s) immediately.</li>
     * <li>Deletes the temporary file to free up server storage.</li>
     * </ol>
     * <p>
     * If the header is invalid, logic attempts to skip bytes to realign the stream, ensuring the socket remains usable.
     */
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
                //System.out.println("File received on server. Size: " + tempFile.length()); // DEBUG PRINT
                // --- SAFE DATABASE LOGGING ---
                try {
                    //System.out.println("Attempting to save log to DB...");
                    // 1. Save a text notification so it appears in the chat history
                    DatabaseManager.saveMessage(username, recipient, "File sent: " + fileName);

                    // 2. Save the file metadata to the new 6th table
                    // (This tracks the file size and name properly)
                    DatabaseManager.saveFileTransfer(username, recipient, fileName, size);
                    //System.out.println(" Log saved!");
                } catch (Exception e) {
                    //System.err.println("DEBUG ERROR: Database save failed, but continuing file transfer.");
                    e.printStackTrace();
                }
                // 3. Forward to Recipient
                //System.out.println("DEBUG: Forwarding to " + recipient); // DEBUG PRINT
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

                //System.out.println("DEBUG: Cycle complete."); // DEBUG PRINT
            }
        } catch (SocketException | EOFException e) {
            //System.out.println("DEBUG: File system stopped for " + username + " (Disconnect)");

        }catch (IOException e) {
            System.err.println("Error in file stream: " + e.getMessage());
        }

    }

    /**
     * Processes administrative commands sent by a standard user.
     * Supported commands include:
     * <ul>
     * <li>{@code /bye}: Disconnects the session.</li>
     * <li>{@code /list}: Requests an updated list of online users.</li>
     * <li>{@code /deleteMe [ID]}: Marks a message as deleted for this specific user only.</li>
     * <li>{@code /deleteAll [ID]}: Deletes a message for everyone and broadcasts a {@code REVOKE} packet.</li>
     * <li>{@code /clearChat [User]}: Wipes local history (standard or AI).</li>
     * </ul>
     *
     * @param command The raw command string received from the client.
     * @throws IOException If the response cannot be sent.
     */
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
        // --- NEW COMMAND: DELETE FOR ME ---
        else if (command.startsWith("/deleteMe")) {
            try {
                String[] parts = command.split(" ");
                long msgId = Long.parseLong(parts[1]);
                String type = (parts.length > 2) ? parts[2] : "REGULAR";
                // Call the  Database method
                DatabaseManager.deleteMessageForMe(this.username, msgId, type);

            } catch (Exception e) { e.printStackTrace(); }
        }
        else if (command.startsWith("/deleteAll")) {
            try {
                long msgId = Long.parseLong(command.split(" ")[1]);
                // 1. Delete in Database
                String result = DatabaseManager.deleteMessageForEveryone(this.username, msgId);
                if (result.equals("SUCCESS")) {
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
    /**
     * Processes privileged commands available only to the "Server" admin account.
     * <p>
     * Currently supports {@code /remove [username]}, which forcibly disconnects a user
     * and removes them from the active session map.
     *
     * @param command The raw command string.
     */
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
    /**
     * Pushes a file from the server (acting as a relay) to this specific client.
     * <p>
     * This method is called by <i>other</i> ClientHandler threads when their user wants
     * to send a file to <i>this</i> user.
     *
     * @param senderName The username of the original sender.
     * @param fileName   The original name of the file.
     * @param file       The temporary file object stored on the server.
     */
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