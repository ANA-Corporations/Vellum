import java.net.*;
import java.io.*;

public class Client {
    private Socket socket;
    private DataInputStream input;
    private DataOutputStream output;

    // This function is always listening or waiting for a messege
    public interface MessageListener {
        void onMessage(String msg); // this function sends the message to gui
    }

    private MessageListener listener;

    // This Constructor distinguish between multiple clients
    public Client(MessageListener listener){
        this.listener = listener;
    }

    public void connect(String ip, int port) throws IOException {
        socket = new Socket(ip, port);
        input = new DataInputStream(socket.getInputStream());
        output = new DataOutputStream(socket.getOutputStream());

        // background thread to receive messages
        new Thread(() -> {
            try {
                while(true){
                    String msg = input.readUTF();
                    listener.onMessage(msg); // send to GUI
                }
            } catch (IOException e) {
                listener.onMessage("Disconnected from server");
            }
        }).start();
    }

    // This Function takes the message from the user and send it to the ClientHandler
    public void sendMessage(String msg) throws IOException {
        output.writeUTF(msg);
//        if(this.socket != null && !msg.contains("all")) {
//            String[] splitMessage = msg.split(":", 2);
//            String recipient = splitMessage[0];
//            recipient = recipient.toUpperCase();
//            String text = splitMessage[1];
//            listener.onMessage("YOU : " + recipient + " (Private) " + text);
//        }
        output.flush();
    }
}

