import java.sql.SQLException;
/**
 * The main entry point for the Vellum Server application.
 * <p>
 * This method orchestrates the startup sequence of the server by performing the following steps:
 * <ol>
 * <li><b>Network Discovery:</b> Initiates the UDP broadcasting service via
 * {@code NetworkDiscoveryManager} to allow clients to find this server.</li>
 * <li><b>Database Initialization:</b> Sets up the database connection using
 * {@code DatabaseManager}. If this fails, the application terminates immediately.</li>
 * <li><b>Network Services:</b> Opens two {@code ServerSocket} connections:
 * <ul>
 * <li>Port 3939 for Chat messages.</li>
 * <li>Port 2323 for File transfers.</li>
 * </ul>
 * </li>
 * </ol>
 * <p>
 * Once initialized, it enters an infinite loop that accepts incoming client connections.
 * For every pair of connections (Chat and File), it instantiates and starts a new
 * {@link ClientHandler} thread to manage that specific client's session.
 *
 * @throws SQLException If the database cannot be initialized (handled internally, exits app).
 * @throws IOException  If the server sockets cannot be opened or a connection fails.
 */
void main() {
    final String IP = "127.0.0.1";//For Server
    final int chatPort = 3939;
    final int filePort = 2323;

    // Scenario 1: Agar ye device SERVER hai
    NetworkDiscoveryManager.startServer();

    // --- 1. INITIALIZE DATABASE ---
    IO.println("------------------------------------------------");
    IO.println("Initializing Vellum Server...");
    try {
        DatabaseManager.initialize();
        IO.println(" Database Initialization: SUCCESS");
    } catch (SQLException e) {
        System.err.println("Database Initialization: FAILED");
        System.err.println("   Reason: " + e.getMessage());
        System.exit(1);
    }

    // --- 2. START NETWORK SERVICES ---
    try (ServerSocket chatSocket = new ServerSocket(chatPort);
         ServerSocket fileSocket = new ServerSocket(filePort)) {
        IO.println("------------------------------------------------");
        IO.println("Chat   Server    started on port: " + chatPort);
        IO.println("File   Server    started on port: " + filePort);
        IO.println("UDP Broadcasting started on port: " + 2828);
        IO.println("------------------------------------------------");
        //Server as a Client
        new ServerHandler(IP, chatPort, filePort).start();

        while (true) {
            Socket cSocket = chatSocket.accept();
            Socket fSocket = fileSocket.accept();
            new ClientHandler(cSocket, fSocket).start();
        }
    } catch (IOException e) {
        e.printStackTrace();
    }
}