import java.io.*;
import java.net.*;
/**
 * A dedicated thread that acts as a local client interface for the Server Administrator.
 * <p>
 * This handler connects back to the server's own ports (Chat and File) to create a
 * special session for the "Server" user. It allows the administrator to:
 * <ul>
 * <li>Send administrative commands (starting with {@code /}) directly from the console.</li>
 * <li>Broadcast messages to "Global" chat or specific users.</li>
 * <li>Monitor incoming chat traffic in the console logs.</li>
 * </ul>
 * <p>
 * Unlike standard clients, this handler is configured to <b>ignore</b> incoming file transfers
 * (consuming and deleting them) to prevent server storage bloat from global broadcasts.
 */
public class ServerHandler extends Thread {
    private String serverAddress;
    private int cPort;
    private int fPort;
    /**
     * Initializes the ServerHandler with the target connection details.
     *
     * @param serverAddress The IP address to connect to (typically localhost/127.0.0.1).
     * @param cPort         The port number used for the Chat service.
     * @param fPort         The port number used for the File transfer service.
     */
    public ServerHandler(String serverAddress, int cPort, int fPort) {
        this.serverAddress = serverAddress;
        this.cPort = cPort;
        this.fPort = fPort;
    }
    /**
     * Executes the main logic for the Server-side client session.
     * <p>
     * This method performs the following lifecycle operations:
     * <ol>
     * <li><b>Connection & Handshake:</b> Establishes socket connections and performs
     * an automatic login using the reserved "Server" credentials (`AUTH|LOGIN|Server|root`).</li>
     *
     * <li><b>Asynchronous Listening:</b> Spawns two background threads:
     * <ul>
     * <li><i>Chat Listener:</i> Prints all incoming messages to the system console.</li>
     * <li><i>File Listener:</i> Reads file headers but discards the binary data
     * (saves to a junk file and deletes it) to keep the stream synchronized without saving content.</li>
     * </ul>
     * </li>
     *
     * <li><b>Command Processing Loop:</b> Enters a blocking loop reading from {@code System.in}.
     * It parses console input to distinguish between raw commands (prefixed with {@code /})
     * and standard chat messages (defaulting to "Global" scope if no recipient is specified).</li>
     * </ol>
     */
    @Override
    public void run() {
        try (Socket chatSocket = new Socket(serverAddress, cPort);
             Socket fileSocket = new Socket(serverAddress, fPort);
             DataInputStream chatInput = new DataInputStream(chatSocket.getInputStream());
             DataOutputStream chatOutput = new DataOutputStream(chatSocket.getOutputStream());
             DataInputStream fileInput = new DataInputStream(fileSocket.getInputStream());
             //DataOutputStream fileOutput = new DataOutputStream(fileSocket.getOutputStream());
             BufferedReader systemInput = new BufferedReader(new InputStreamReader(System.in))) {

            // --- 1. PERFORM AUTO-LOGIN ---
            // Send the new Protocol Command: AUTH | TYPE | USERNAME | PASSWORD
            chatOutput.writeUTF("AUTH|LOGIN|Server|root");
            chatOutput.flush();

            // --- 2. START LISTENING THREADS ---
            // Thread to print incoming messages
            new Thread(() -> {
                try {
                    while (true) {
                        String message = chatInput.readUTF();
                        System.out.println(message);
                    }
                } catch (IOException ignored) {
                    System.out.println(" Server Disconnected ");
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