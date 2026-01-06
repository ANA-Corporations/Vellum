import java.net.*;
import java.io.*;

public class Client {

    /**
     * Manages the client-side networking logic for the application.
     * <p>
     * This class operates on a dual-socket architecture:
     * <ul>
     * <li><b>Chat Socket:</b> Handles command signaling and text communication.</li>
     * <li><b>File Socket:</b> Dedicated channel for binary file transfers to prevent blocking chat traffic.</li>
     * </ul>
     * <p>
     * It utilizes {@link MessageListener} and {@link ProgressListener} interfaces to decouple
     * networking operations from the User Interface, allowing asynchronous updates.
     */

    private Socket chatSocket;
    private Socket fileSocket;
    private DataInputStream chatInput;
    private DataOutputStream chatOutput;
    private DataInputStream fileInput;
    private DataOutputStream fileOutput;

    private static final String DOWNLOAD_DIR = System.getProperty("user.home") + "/Downloads/";

    /**
     * Functional interface for handling incoming text messages or system notifications.
     */
    public interface MessageListener { void onMessage(String msg); }
    // Interface for progress
    /**
     * Functional interface for tracking file transfer progress.
     */
    public interface ProgressListener {
        /**
         * Called when bytes are transferred.
         * @param fileName The name of the file being transferred.
         * @param percent  The completion percentage (0.0 to 1.0).
         */
        void onProgress(String fileName, double percent);
    }

    private MessageListener messageListener;
    private ProgressListener progressListener;
    /**
     * Initializes the client with specific UI callbacks.
     *
     * @param msgListener  Callback to handle incoming chat messages.
     * @param progListener Callback to handle file transfer progress bars.
     */
    public Client(MessageListener msgListener, ProgressListener progListener) {
        this.messageListener = msgListener;
        this.progressListener = progListener;
    }
    // Add this setter so we can switch listeners after Login is finished
    /**
     * Updates the message listener (useful for switching between Login UI and Chat UI).
     * @param newMessageListener The new listener implementation.
     */
    public void setMessageListener(MessageListener newMessageListener) {
        this.messageListener = newMessageListener;
    }
    /**
     * Updates the progress listener.
     * @param progressListener The new listener implementation.
     */
    public void setProgressListener(ProgressListener progressListener) {
        this.progressListener = progressListener;
    }
    /**
     * Establishes connections to the server and starts listener threads.
     * <p>
     * This method performs the following:
     * <ol>
     * <li>Connects the Chat and File sockets to the specified IP and ports.</li>
     * <li>Spawns a <b>Chat Thread</b> that continuously listens for incoming UTF messages.</li>
     * <li>Spawns a <b>File Thread</b> that listens for incoming file headers, initiates downloads
     * to the user's "Downloads" directory, and reports progress.</li>
     * </ol>
     *
     * @param ip    The server IP address.
     * @param cPort The Chat port.
     * @param fPort The File port.
     * @throws IOException If the connection cannot be established.
     */
    public void connect(String ip, int cPort, int fPort) throws IOException {
        chatSocket = new Socket(ip, cPort);
        chatInput = new DataInputStream(chatSocket.getInputStream());
        chatOutput = new DataOutputStream(chatSocket.getOutputStream());
        fileSocket = new Socket(ip, fPort);
        fileInput = new DataInputStream(fileSocket.getInputStream());
        fileOutput = new DataOutputStream(fileSocket.getOutputStream());

        // Chat Thread
        new Thread(() -> {
            try {
                while(true) messageListener.onMessage(chatInput.readUTF());
            } catch (IOException e) {
                messageListener.onMessage("SYSTEM|System| |Disconnected from server");
            }
        }).start();

        // File Thread
        new Thread(() -> {
            try {
                while (true) {
                    String header = fileInput.readUTF();
                    long size = fileInput.readLong();
                    String[] parts = header.split("\\|");
                    String fileName = parts[1];

                    messageListener.onMessage("SYSTEM|System| |Starting download: " + fileName);

                    // PASS CALLBACK TO FILEHANDLER
                    FileHandler.receiveFile(DOWNLOAD_DIR + fileName, fileInput, size, (read, total) -> {
                        if (progressListener != null) {
                            double percent = (double) read / total;
                            progressListener.onProgress(fileName, percent);
                        }
                    });

                    messageListener.onMessage("SYSTEM|System| |File saved to Downloads: " + fileName);
                    // Reset progress bar to 0 (or 100) when done
                    if (progressListener != null) progressListener.onProgress(fileName, 0.0);
                }
            } catch (IOException e) { }
        }).start();
    }
    /**
     * Transmits a text message or command to the server via the Chat socket.
     *
     * @param msg The protocol-formatted message string.
     * @throws IOException If the output stream is disconnected or fails.
     */

    public void sendMessage(String msg) throws IOException {
        chatOutput.writeUTF(msg);
        chatOutput.flush();
    }
    /**
     * Uploads a file to the server for a specific recipient.
     * <p>
     * This method is {@code synchronized} to ensure that file streams do not overlap
     * if multiple uploads are triggered simultaneously. It follows the protocol:
     * <ol>
     * <li>Send Header: {@code Recipient|Filename}</li>
     * <li>Send File Size: {@code long}</li>
     * <li>Stream Binary Data (using {@link FileHandler}).</li>
     * </ol>
     *
     * @param recipient The username of the target recipient (or "Global").
     * @param file      The {@link File} object to upload.
     * @throws IOException If the file cannot be read or the socket connection fails.
     */
    public synchronized void sendFile(String recipient, File file) throws IOException {
        final String fileName = file.getName();
        final long totalSize = file.length();

        // 1. Header (Recipient | Filename)
        fileOutput.writeUTF(recipient + "|" + fileName);
        fileOutput.writeLong(totalSize);

        FileHandler.sendFile(file, fileOutput, (sent, total) -> {
            if (progressListener != null) {

                double percent = (double) sent / total;

                progressListener.onProgress(fileName, percent);
            }
        });


        if (progressListener != null) {
            // 0.0 bhejna progress bar ko hide kar dega, jaisa updateProgress method mein set hai
            progressListener.onProgress(fileName, 0.0);
        }

       }
    /**
     * Verifies if the client currently holds an active connection to the server.
     *
     * @return {@code true} if the Chat socket is initialized, connected, and currently open; {@code false} otherwise.
     */
    public boolean isConnected() {
        // Agar chatSocket null nahi hai AUR woh connected hai AUR band nahi hua hai
        return chatSocket != null && chatSocket.isConnected() && !chatSocket.isClosed();
    }
}