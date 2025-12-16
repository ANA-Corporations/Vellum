import java.net.*;
import java.io.*;
import java.util.function.BiConsumer;

public class Client {
    private Socket chatSocket;
    private Socket fileSocket;
    private DataInputStream chatInput;
    private DataOutputStream chatOutput;
    private DataInputStream fileInput;
    private DataOutputStream fileOutput;

    private static final String DOWNLOAD_DIR = System.getProperty("user.home") + "/Downloads/";

    public interface MessageListener { void onMessage(String msg); }
    // NEW: Interface for progress
    public interface ProgressListener { void onProgress(String fileName, double percent); }

    private MessageListener messageListener;
    private ProgressListener progressListener;

    public Client(MessageListener msgListener, ProgressListener progListener) {
        this.messageListener = msgListener;
        this.progressListener = progListener;
    }
    // Add this setter so we can switch listeners after Login is finished
    public void setMessageListener(MessageListener newMessageListener) {
        this.messageListener = newMessageListener;
    }
    public void setProgressListener(ProgressListener progressListener) {
        this.progressListener = progressListener;
    }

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

    public void sendMessage(String msg) throws IOException {
        chatOutput.writeUTF(msg);
        chatOutput.flush();
    }

    public synchronized void sendFile(String recipient, File file) throws IOException {
        final String fileName = file.getName();
        final long totalSize = file.length();

        // 1. Header (Recipient | Filename) bhejein
        fileOutput.writeUTF(recipient + "|" + fileName);
        fileOutput.writeLong(totalSize);

        // ✅ FIX: 'long' types hata dein, yaqeen karein ke woh 'sent' aur 'total' ko pehchanay
        FileHandler.sendFile(file, fileOutput, (sent, total) -> {
            if (progressListener != null) {

                // Ab ye theek chalega
                double percent = (double) sent / total;

                progressListener.onProgress(fileName, percent);
            }
        });

        // 3. Upload complete hone par progress bar/spinner ko reset karein (0.0 ya 1.0)
        if (progressListener != null) {
            // 0.0 bhejna progress bar ko hide kar dega, jaisa updateProgress method mein set hai
            progressListener.onProgress(fileName, 0.0);
        }

       }
    /**
     * Checks if the client currently holds an active connection to the server.
     * @return true if both chat and file sockets are connected and not closed.
     */
    public boolean isConnected() {
        // Agar chatSocket null nahi hai AUR woh connected hai AUR band nahi hua hai
        return chatSocket != null && chatSocket.isConnected() && !chatSocket.isClosed();
    }
}