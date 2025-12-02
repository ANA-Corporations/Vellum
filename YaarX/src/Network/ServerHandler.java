import java.io.*;
import java.net.*;

public class ServerHandler extends Thread {
    private String serverAddress;
    private int port;

    public ServerHandler(String serverAddress, int port) {
        this.serverAddress = serverAddress;
        this.port = port;
    }

    @Override
    public void run() {
        try (Socket socket = new Socket(serverAddress, port);
             DataInputStream input = new DataInputStream(socket.getInputStream());
             DataOutputStream output = new DataOutputStream(socket.getOutputStream());
             BufferedReader systemInput = new BufferedReader(new InputStreamReader(System.in))) {


            String command = input.readUTF();
            output.writeUTF("Server");
            output.flush();

            // Thread to receive messages
            new Thread(() -> {
                try {
                    while (true) {
                        String message = input.readUTF();
                        System.out.println(message);
                    }
                } catch (IOException Ignored) {
                }
            }).start();

            // Allow server admin to type and send messages
            System.out.println("[Server Console Ready. Type 'ALL: message' or 'username: message']");
            String message;
            while ((message = systemInput.readLine()) != null) {
                output.writeUTF(message);
                output.flush();
            }

        } catch (IOException e) {
            e.printStackTrace();
        }
    }
}