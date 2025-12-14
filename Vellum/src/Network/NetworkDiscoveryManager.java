import java.io.IOException;
import java.net.*;

public class NetworkDiscoveryManager {

    // ✅ Upgrade 1: Configuration ek jagah (No Magic Strings/Numbers)
    private static final int DISCOVERY_PORT = 8888;
    private static final String REQUEST_MSG = "DISCOVER_VELLUM_REQUEST";
    private static final String RESPONSE_MSG = "VELLUM_SERVER_HERE";
    private static final int TIMEOUT_MS = 2000;

    // Server ko control karne ke liye flag
    private static volatile boolean isServerRunning = false;

    // ===========================
    // 🖥️ SERVER SIDE (Service)
    // ===========================
    public static void startServer() {
        if (isServerRunning) return; // Pehle se chal raha hai toh ignore karo
        isServerRunning = true;

        // ✅ Upgrade 2: Threading (App Hang nahi hoga)
        new Thread(() -> {
            System.out.println("🟢 Server Service Started...");
            try (DatagramSocket socket = new DatagramSocket(DISCOVERY_PORT, InetAddress.getByName("0.0.0.0"))) {
                socket.setBroadcast(true);

                while (isServerRunning) {
                    try {
                        byte[] recvBuf = new byte[15000];
                        DatagramPacket packet = new DatagramPacket(recvBuf, recvBuf.length);

                        System.out.println("⏳ Server is waiting for packet..."); // <-- ADD THIS
                        socket.receive(packet); // Wait for packet
                        System.out.println("📨 Packet Received!"); // <-- ADD THIS

                        String message = new String(packet.getData(), 0, packet.getLength(), "UTF-8").trim();

                        if (message.equals(REQUEST_MSG)) {
                            System.out.println("👀 Request received from: " + packet.getAddress().getHostAddress());

                            byte[] sendData = RESPONSE_MSG.getBytes("UTF-8");
                            DatagramPacket sendPacket = new DatagramPacket(
                                    sendData, sendData.length, packet.getAddress(), packet.getPort()
                            );
                            socket.send(sendPacket);
                        }
                    } catch (IOException e) {
                        System.err.println("⚠️ Packet Error: " + e.getMessage());
                    }
                }
            } catch (Exception e) {
                System.err.println("❌ Server Error: " + e.getMessage());
            } finally {
                isServerRunning = false;
            }
        }).start();
    }

    public static void stopServer() {
        isServerRunning = false;
        System.out.println("🔴 Server Stopping...");
    }

    // ===========================
    // 🔍 CLIENT SIDE (Discovery)
    // ===========================

    // ✅ Upgrade 3: Interface (Callback) - Result aane par code chalega
    public interface DiscoveryListener {
        void onServerFound(String ipAddress);
        void onScanFailed(String reason);
    }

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
                System.out.println("📡 Broadcast sent, waiting for reply...");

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