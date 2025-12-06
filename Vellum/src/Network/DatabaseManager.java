import java.sql.*;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;

public class DatabaseManager {

    // --- CONFIGURATION ---
    // Split URL to allow connecting to MySQL Server before the DB exists
    private static final String BASE_URL = "jdbc:mysql://localhost:3306/";
    private static final String DB_NAME = "Vellum_DataBase";
    private static final String FULL_URL = BASE_URL + DB_NAME;

    private static final String USER = "root";
    private static final String PASS = "root";

    // --- 1. INITIALIZATION (Run on Startup) ---
    public static void initialize() throws SQLException {
        // A. Connect to MySQL Server (No DB selected yet) to create DB
        try (Connection conn = DriverManager.getConnection(BASE_URL, USER, PASS);
             Statement stmt = conn.createStatement()) {

            // Create Database
            stmt.executeUpdate("CREATE DATABASE IF NOT EXISTS " + DB_NAME);
        }

        // B. Connect to the actual Database to create Tables
        try (Connection conn = getConnection();
             Statement stmt = conn.createStatement()) {

            // 1. Users Table
            String userTable = "CREATE TABLE IF NOT EXISTS users (" +
                    "id INT AUTO_INCREMENT PRIMARY KEY, " +
                    "username VARCHAR(50) NOT NULL UNIQUE, " +
                    "password_hash VARCHAR(255) NOT NULL, " +
                    "salt VARCHAR(255) NOT NULL, " +
                    "created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP" +
                    ") CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci";
            stmt.executeUpdate(userTable);

            // 2. Messages Table
            String msgTable = "CREATE TABLE IF NOT EXISTS messages (" +
                    "id BIGINT AUTO_INCREMENT PRIMARY KEY, " +
                    "sender_id INT NOT NULL, " +
                    "recipient_id INT NULL, " +
                    "content TEXT NOT NULL, " +
                    "is_file BOOLEAN DEFAULT FALSE, " +
                    "sent_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP, " +
                    "FOREIGN KEY (sender_id) REFERENCES users(id) ON DELETE CASCADE, " +
                    "FOREIGN KEY (recipient_id) REFERENCES users(id) ON DELETE CASCADE" +
                    ") CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci";
            stmt.executeUpdate(msgTable);

            // 3. Ensure 'Server' user exists (for system messages)
            createSystemUser(conn);
        }
    }

    private static void createSystemUser(Connection conn) {
        try {
            PreparedStatement check = conn.prepareStatement("SELECT id FROM users WHERE username = 'Server'");
            ResultSet rs = check.executeQuery();
            if (!rs.next()) {
                // Create Server User with dummy credentials
                PreparedStatement insert = conn.prepareStatement(
                        "INSERT INTO users (username, password_hash, salt) VALUES ('Server', 'SYS_HASH', 'SYS_SALT')");
                insert.executeUpdate();
                System.out.println("DEBUG: Created 'Server' account in database.");
            }
        } catch (SQLException e) {
            e.printStackTrace();
        }
    }

    // --- CONNECTION HELPERS ---
    private static Connection getConnection() throws SQLException {
        return DriverManager.getConnection(FULL_URL, USER, PASS);
    }

    // Kept for backward compatibility
    public static void testConnection() throws SQLException {
        try (Connection conn = getConnection()) {
            if (!conn.isValid(2)) throw new SQLException("Connection is invalid.");
        }
    }

    // --- AUTHENTICATION ---
    public static boolean registerUser(String username, String password) {
        String salt = generateSalt();
        String hash = hashPassword(password, salt);
        String sql = "INSERT INTO users (username, password_hash, salt) VALUES (?, ?, ?)";

        try (Connection conn = getConnection();
             PreparedStatement pstmt = conn.prepareStatement(sql)) {
            pstmt.setString(1, username);
            pstmt.setString(2, hash);
            pstmt.setString(3, salt);
            pstmt.executeUpdate();
            return true;
        } catch (SQLException e) {
            System.out.println("Registration Error: " + e.getMessage());
            return false;
        }
    }

    public static boolean loginUser(String username, String password) {
        String sql = "SELECT password_hash, salt FROM users WHERE username = ?";

        try (Connection conn = getConnection();
             PreparedStatement pstmt = conn.prepareStatement(sql)) {
            pstmt.setString(1, username);
            ResultSet rs = pstmt.executeQuery();

            if (rs.next()) {
                String storedHash = rs.getString("password_hash");
                String storedSalt = rs.getString("salt");
                String checkHash = hashPassword(password, storedSalt);
                return storedHash.equals(checkHash);
            }
        } catch (SQLException e) {
            e.printStackTrace();
        }
        return false;
    }

    // --- MESSAGING ---
    public static void saveMessage(String sender, String recipient, String content, boolean isFile) {
        String sql = "INSERT INTO messages (sender_id, recipient_id, content, is_file) " +
                "VALUES (" +
                "(SELECT id FROM users WHERE username = ?), " +
                "(SELECT id FROM users WHERE username = ?), " +
                "?, ?)";

        try (Connection conn = getConnection();
             PreparedStatement pstmt = conn.prepareStatement(sql)) {
            pstmt.setString(1, sender);
            if (recipient.equalsIgnoreCase("Global")) {
                pstmt.setObject(2, null);
            } else {
                pstmt.setString(2, recipient);
            }
            pstmt.setString(3, content);
            pstmt.setBoolean(4, isFile);
            pstmt.executeUpdate();
        } catch (SQLException e) {
            e.printStackTrace();
        }
    }

    // --- HISTORY ---
    public static List<String> getFullHistory(String username) {
        List<String> history = new ArrayList<>();
        String sql = "SELECT " +
                "u_sender.username AS sender, " +
                "COALESCE(u_recip.username, 'Global') AS recipient, " +
                "m.content, m.sent_at " +
                "FROM messages m " +
                "JOIN users u_sender ON m.sender_id = u_sender.id " +
                "LEFT JOIN users u_recip ON m.recipient_id = u_recip.id " +
                "WHERE (u_sender.username = ?) " +
                "   OR (u_recip.username = ?) " +
                "   OR (m.recipient_id IS NULL) " +
                "ORDER BY m.sent_at ASC";

        try (Connection conn = getConnection();
             PreparedStatement pstmt = conn.prepareStatement(sql)) {
            pstmt.setString(1, username);
            pstmt.setString(2, username);
            ResultSet rs = pstmt.executeQuery();

            while (rs.next()) {
                String s = rs.getString("sender");
                String r = rs.getString("recipient");
                String c = rs.getString("content");
                String t = rs.getTimestamp("sent_at").toLocalDateTime()
                        .format(java.time.format.DateTimeFormatter.ofPattern("hh:mm a"));
                history.add("HISTORY|" + s + "|" + r + "|" + t + "|" + c);
            }
        } catch (SQLException e) {
            e.printStackTrace();
        }
        return history;
    }

    // --- SECURITY HELPERS ---
    private static String generateSalt() {
        SecureRandom random = new SecureRandom();
        byte[] salt = new byte[16];
        random.nextBytes(salt);
        return Base64.getEncoder().encodeToString(salt);
    }

    private static String hashPassword(String password, String salt) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            md.update(Base64.getDecoder().decode(salt));
            byte[] hashedPassword = md.digest(password.getBytes());
            return Base64.getEncoder().encodeToString(hashedPassword);
        } catch (Exception e) {
            throw new RuntimeException("Hashing failed", e);
        }
    }
}