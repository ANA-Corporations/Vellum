import java.io.*;
import java.net.*;

public class Server {
    public static void main(String[] args){
        final String  IP = "127.0.0.1";
        final int port=19239;
        try(ServerSocket serverSocket=new ServerSocket(port)){
            System.out.println("Server has started at port:"+port);
            //creates a socket for a server
            new ServerHandler (IP,port).start();
            while(true){

                Socket socket=serverSocket.accept();
                new ClientHandler(socket).start();


            }

        }
        catch (IOException e){
            e.printStackTrace();
        }

    }

}
