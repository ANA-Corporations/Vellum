import java.io.IOException;
import java.net.*;
/**
 * Manages automatic server discovery on the local network using UDP Broadcasting.
 * <p>
 * This class eliminates the need for users to manually enter IP addresses.
 * It operates in two modes:
 * <ul>
 * <li><b>Server Mode:</b> Listens for broadcast packets and responds with its presence.</li>
 * <li><b>Client Mode:</b> Broadcasts a search signal to the entire subnet and waits for the server to identify itself.</li>
 * </ul>
 */
public class NetworkDiscoveryManager {

    private static final int DISCOVERY_PORT = 2828;
    private static final String REQUEST_MSG = "DISCOVER_VELLUM_REQUEST";
    private static final String RESPONSE_MSG = "VELLUM_SERVER_HERE";
    private static final int TIMEOUT_MS = 2000;

    // Server ko control karne ke liye flag
    private static volatile boolean isServerRunning = false;
    /**
     * Starts the UDP listener service on the Server.
     * <p>
     * This method spins up a background thread that binds to all available network interfaces
     * (0.0.0.0) on port 2828. It continuously listens for the magic packet
     * {@code "DISCOVER_VELLUM_REQUEST"}. When received, it replies directly to the
     * sender's IP, effectively confirming the server's existence and address.
     */

    public static void startServer() {
        if (isServerRunning) return; // Pehle se chal raha hai toh ignore karo
        isServerRunning = true;

        //Upgrade 2: Threading (App Hang nahi hoga)
        new Thread(() -> {
            System.out.println("Server Service Started...");
            try (DatagramSocket socket = new  DatagramSocket(DISCOVERY_PORT, InetAddress.getByName("0.0.0.0"))) {
                socket.setBroadcast(true);

                while (isServerRunning) {
                    try {
                        byte[] recvBuf = new byte[15000];
                        DatagramPacket packet = new DatagramPacket(recvBuf, recvBuf.length);

                        System.out.println("Server is waiting for packet..."); 
                        socket.receive(packet); // Wait for packet
                        String message = new String(packet.getData(), 0, packet.getLength(), "UTF-8").trim();

                        if (message.equals(REQUEST_MSG)) {
                            System.out.println("Request received from: " + packet.getAddress().getHostAddress());

                            byte[] sendData = RESPONSE_MSG.getBytes("UTF-8");
                            DatagramPacket sendPacket = new DatagramPacket(
                                    sendData, sendData.length, packet.getAddress(), packet.getPort()
                            );
                            socket.send(sendPacket);
                        }
                    } catch (IOException e) {
                        System.err.println("Packet Error: " + e.getMessage());
                    }
                }
            } catch (Exception e) {
                System.err.println("Server Error: " + e.getMessage());
            } finally {
                isServerRunning = false;
            }
        }).start();
    }
    /**
     * Gracefully stops the discovery service.
     * <p>
     * Sets the internal {@code isServerRunning} flag to false, causing the listener loop
     * to terminate after the next cycle or timeout.
     */

//    public static void stopServer() {
//        isServerRunning = false;
//        System.out.println("Server Stopping...");
//    }

    /**
     * Callback interface for handling asynchronous discovery results.
     */
    //Upgrade 3: Interface (Callback) - Result aane par code chalega
    public interface DiscoveryListener {
        void onServerFound(String ipAddress);
        void onScanFailed(String reason);
    }
    /**
     * Initiates a scan for the Vellum Server on the local network.
     * <p>
     * <b>Workflow:</b>
     * <ol>
     * <li>Broadcasts a {@code "DISCOVER_VELLUM_REQUEST"} packet to {@code 255.255.255.255} (the whole subnet).</li>
     * <li>Waits up to 2 seconds (defined by {@code TIMEOUT_MS}) for a valid response.</li>
     * <li>If a server responds with {@code "VELLUM_SERVER_HERE"}, the {@code onServerFound} callback is triggered with the Server's IP.</li>
     * <li>If the timeout expires or an error occurs, the {@code onScanFailed} callback is triggered.</li>
     * </ol>
     *
     * @param listener The callback implementation to handle the success or failure of the scan.
     */
    public static void findServer(DiscoveryListener listener) {
        new Thread(() -> {
            DatagramSocket socket = null;
            try {
                socket = new DatagramSocket();
                socket.setBroadcast(true);
                socket.setSoTimeout(TIMEOUT_MS);

                // 1. Send Broadcast
                byte[] sendData = REQUEST_MSG.getBytes("UTF-8");
                DatagramPacket sendPacket = new DatagramPacket(
                        //255.255.255.255
                        sendData, sendData.length, InetAddress.getByName("255.255.255.255"), DISCOVERY_PORT
                );
                socket.send(sendPacket);
               // System.out.println("Broadcast sent, waiting for reply...");

                // 2. Wait for Response
                byte[] recvBuf = new byte[15000];
                DatagramPacket receivePacket = new DatagramPacket(recvBuf, recvBuf.length);


                socket.receive(receivePacket);


                // 3. Validate Response
                String message = new String(receivePacket.getData(), 0, receivePacket.getLength(), "UTF-8").trim();
                if (message.equals(RESPONSE_MSG)) {
                    // Success! IP mil gayi
                    String serverIp = receivePacket.getAddress().getHostAddress();
                    listener.onServerFound(serverIp);
                } else {
                    listener.onScanFailed("Unknown response received");
                }

            } catch (SocketTimeoutException e) {
                listener.onScanFailed("No server found (Timeout)");
            } catch (Exception e) {
                listener.onScanFailed("Error: " + e.getMessage());
            } finally {
                if (socket != null && !socket.isClosed()) {
                    socket.close();
                }
            }
        }).start();
    }
}