import java.io.*;
import java.security.PublicKey;
import java.util.*;
import java.net.*;
import java.util.concurrent.ConcurrentHashMap;

public class ClientHandler extends Thread {
    private Socket socket;
    private   String username;
    private boolean forceRemoved = false;
    private DataInputStream input;
    private DataOutputStream output;
    public static Map<String, ClientHandler> clients=new ConcurrentHashMap<>();

    public ClientHandler(Socket socket) throws IOException{
        this.socket=socket;
        input=new DataInputStream(socket.getInputStream());
        output=new DataOutputStream(socket.getOutputStream());
        boolean isAuthentic = false;
        while (!isAuthentic) {

            output.writeUTF("Your Name ?  ");
            String name = input.readUTF();

            boolean exists = false;

            for (ClientHandler user : clients.values()) {
                if (user != null && user.username.equalsIgnoreCase(name)) {
                    exists = true;
                    break;
                }
            }

            if (exists) {
                output.writeUTF("Username already exists. Please enter a unique username [abc123]...");
            } else {
                this.username = name;
                // finally accept the username
                isAuthentic = true;
            }
        }


        synchronized (clients){
            clients.put(username,this);
        }
        if (!(username.equalsIgnoreCase("server"))) {
            broadcast("Server : USER_JOIN:" + username.toUpperCase() );
            String sentence = "Server : USER_LIST:";
            for (ClientHandler x : clients.values()){
                sentence = sentence.concat(x.username+",");
            }
            broadcast(sentence);
            output.writeUTF("[Type 'ALL: message' or 'username: message'] /help -> List of Commands");
        }
    }

    @Override
    public void run(){
        String recipient= "";
        String msg="";
        try{
            while (true){
                String message=input.readUTF();
                if (message.contains("/")){
                    if (username.equals("Server")){
                        ServerCommands(message);
                    }
                    else{
                        clientCommands(message);
                    }
                }
                else if(message.contains(":")){
                    String[] splitMessage=message.split(":",2);
                    recipient =splitMessage[0];
                    msg =splitMessage[1];
                    if(recipient.equalsIgnoreCase("ALL")){
                        broadcast(username,msg);
                    }
                    else {
                        privateMessage(username,recipient,username.toUpperCase()+" (private) "+msg);
                    }
                }
                else{
                    output.writeUTF("Invalid Format (recipient:message)");
                }
            }
        }
        catch (IOException e){
            if (!forceRemoved) {  // only broadcast if not force-removed
                broadcast(username + " Disconnected");
            }
        }
        finally {
            synchronized (clients) {
                if (!forceRemoved && clients.containsKey(username)) {
                    clients.remove(username);
                    broadcast("Server: " + username + " has left the chat");
                }
            }
            try {
                socket.close();
            } catch (IOException ignored) {}

        }
    }

    private void privateMessage(String sender ,String recipient, String message){
        synchronized (clients){
            ClientHandler client= null;
            ClientHandler send = clients.get(sender);
            // Find recipient ignoring case
            for (String key : clients.keySet()) {
                if (key.equalsIgnoreCase(recipient)) {
                    client = clients.get(key);
                    break;
                }
            }
            try{
                if(client!=null){
                    client.output.writeUTF(message);
                }
                else{
                    send.output.writeUTF("Error "+recipient+" not found");
                }
            }
            catch (IOException e){
                System.out.println("Error Sending Message to " +recipient);

            }

        }
    }

    private  void broadcast(String sender ,String message){
        synchronized (clients){
            for(ClientHandler client : clients.values()) {
                try {
                    if (client != null && !client.socket.isClosed()) {
                        client.output.writeUTF(username+" : "+message);
                    } else {
                        output.writeUTF("Error " + client + " not found or disconnected...");
                    }
                }
                catch (IOException e){
                    System.out.println("Error Sending message to "+client.username);
                }
            }
        }
    }

    private  void broadcast(String message){
        synchronized (clients){
            for(ClientHandler client : clients.values()) {
                if (client != null) {
                    try {
                        if (!client.socket.isClosed()) {
                            client.output.writeUTF(message);
                        }
                    } catch (IOException e) {
                        System.out.println("Error sending message to " + client.username + ", removing...");
                        clients.remove(client.username);
                    }

                }
            }
        }
    }
    private  void clientCommands(String command) throws IOException{
        if (command.equalsIgnoreCase("/bye")){

            broadcast("Server : USER_LEFT:" + username.toUpperCase());
            socket.close();
            clients.remove(username);
            String sentence = "Server : USER_LIST:";
            for (ClientHandler x : clients.values()){
                sentence = sentence.concat(x.username+",");
            }
            broadcast(sentence);

        }
        else if (command.equalsIgnoreCase("/list")){
            output.writeUTF("List of all Connected Clients");
            synchronized (clients){

                String users = ""+clients.keySet();
                output.writeUTF(users);
            }
        }
        else if (command.equalsIgnoreCase("/help")) {
            output.writeUTF("/bye -> Logout\n/list -> List of All Connected Users\n/help -> List of Commands");

        }
        else {
            output.writeUTF("Invalid Command..");
        }
    }
    private  void ServerCommands(String command) throws IOException {
        if (command.contains("/remove")){
            String[] splitUserName = command.split(" ",2);
            String user = splitUserName[1];
            if (user!= null) {
                for (ClientHandler removedUser : clients.values()) {
                    if (user.equalsIgnoreCase(removedUser.username)) {
                        removedUser.output.writeUTF("You have been removed from the Group Chat..");
                        removedUser.forceRemoved = true;
                        removedUser.socket.close();
                        clients.remove(removedUser.username);
                        //To update userlist
                        broadcast("The User " + removedUser.username.toUpperCase() + " has been removed from the Chat...");
                        String sentence = "Server : USER_LIST:";
                        for (ClientHandler x : clients.values()){
                            sentence = sentence.concat(x.username+",");
                        }
                        broadcast(sentence);
                        break;
                    }
                }
            }else {
                output.writeUTF("User not Found...");
            }

        } else if (command.equalsIgnoreCase("/system.close")) {
            broadcast("System is shutting down in...");

            for (int i = 5; i > 0; i--) {
                broadcast(String.valueOf(i));
                try {
                    Thread.sleep(1000);
                } catch (InterruptedException e) {
                    e.printStackTrace();
                }
            }

            broadcast("System is now shutting down. Goodbye!");

            //  close all sockets
            for (ClientHandler client : clients.values()) {
                client.forceRemoved = true;
                try {
                    client.output.writeUTF("Connection closed.");
                    client.socket.close();
                } catch (IOException ignored) {}
            }

            System.exit(0);
        } else if (command.equalsIgnoreCase("/list")){
            output.writeUTF("List of all Connected Clients");
            synchronized (clients){

                String users = ""+clients.keySet();
                output.writeUTF(users);
            }
        }
        else if (command.equalsIgnoreCase("/help")) {
            output.writeUTF("/remove [user] -> Remove User\n/system.close -> Server shutdown\n/list -> List of All Connected Users\n/help -> List of Commands");

        }
        else {
            output.writeUTF("Invalid Command..");
        }


    }

    public String getUsername(){
        return username;
    }
}





