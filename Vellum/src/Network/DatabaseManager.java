import java.sql.*;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;

public class DatabaseManager {

    private static final String BASE_URL = "jdbc:mysql://localhost:3306/";
    private static final String DB_NAME = "Vellum_DataBase";
    // FIX: Changed UTC to SYSTEM so message times match your computer
    private static final String FULL_URL = BASE_URL + DB_NAME + "?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=Asia/Karachi";
    private static final String USER = "root";
    private static final String PASS = "root";

    public static void initialize() throws SQLException {
        try (Connection conn = DriverManager.getConnection(BASE_URL, USER, PASS);
             Statement stmt = conn.createStatement()) {
            stmt.executeUpdate("CREATE DATABASE IF NOT EXISTS " + DB_NAME);
        }

        try (Connection conn = getConnection(); Statement stmt = conn.createStatement()) {

            // 1. USERS
            stmt.executeUpdate("CREATE TABLE IF NOT EXISTS users (" +
                    "id INT AUTO_INCREMENT PRIMARY KEY, " +
                    "username VARCHAR(50) NOT NULL UNIQUE, " +
                    "password_hash VARCHAR(255) NOT NULL, " +
                    "salt VARCHAR(255) NOT NULL, " +
                    "role VARCHAR(20) DEFAULT 'USER', " +
                    "created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP" +
                    ") CHARACTER SET utf8mb4");

            // 2. MESSAGES
            stmt.executeUpdate("CREATE TABLE IF NOT EXISTS messages (" +
                    "id BIGINT AUTO_INCREMENT PRIMARY KEY, " +
                    "sender_id INT NOT NULL, " +
                    "recipient_id INT NULL, " +
                    "content TEXT NOT NULL, " +
                    "sent_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP, " +
                    "is_revoked BOOLEAN DEFAULT FALSE, " +
                    "FOREIGN KEY (sender_id) REFERENCES users(id) ON DELETE CASCADE, " +
                    "FOREIGN KEY (recipient_id) REFERENCES users(id) ON DELETE CASCADE" +
                    ") CHARACTER SET utf8mb4");

            // 3. DELETION LOGS
            stmt.executeUpdate("CREATE TABLE IF NOT EXISTS deletion_logs (" +
                    "user_id INT, " +
                    "message_id BIGINT, " +
                    "deleted_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP, " +
                    "PRIMARY KEY (user_id, message_id), " +
                    "FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE, " +
                    "FOREIGN KEY (message_id) REFERENCES messages(id) ON DELETE CASCADE" +
                    ")");

            // 4. CHAT CLEARS
            stmt.executeUpdate("CREATE TABLE IF NOT EXISTS chat_clears (" +
                    "user_id INT, " +
                    "other_user_id INT, " +
                    "cleared_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP, " +
                    "PRIMARY KEY (user_id, other_user_id), " +
                    "FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE, " +
                    "FOREIGN KEY (other_user_id) REFERENCES users(id) ON DELETE CASCADE" +
                    ")");

            // 5. FILE TRANSFERS
            stmt.executeUpdate("CREATE TABLE IF NOT EXISTS file_transfers (" +
                    "id BIGINT AUTO_INCREMENT PRIMARY KEY, " +
                    "sender_id INT NOT NULL, " +
                    "recipient_id INT NULL, " +
                    "file_name VARCHAR(255), " +
                    "file_size BIGINT, " +
                    "sent_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP, " +
                    "FOREIGN KEY (sender_id) REFERENCES users(id), " +
                    "FOREIGN KEY (recipient_id) REFERENCES users(id)" +
                    ")");

            // 6. AI CHAT LOGS
            stmt.executeUpdate("CREATE TABLE IF NOT EXISTS ai_chat_logs (" +
                    "id BIGINT AUTO_INCREMENT PRIMARY KEY, " +
                    "user_id INT NOT NULL, " +
                    "sender_type ENUM('USER', 'AI') NOT NULL, " +
                    "content TEXT NOT NULL, " +
                    "sent_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP, " +
                    "FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE" +
                    ") CHARACTER SET utf8mb4");

            createSystemUser(conn);
        }
    }

    private static void createSystemUser(Connection conn) {
        try {
            // Create Server Admin
            PreparedStatement check = conn.prepareStatement("SELECT id FROM users WHERE username = 'Server'");
            if (!check.executeQuery().next()) {
                conn.createStatement().executeUpdate(
                        "INSERT INTO users (username, password_hash, salt, role) VALUES ('Server', 'SYS', 'SYS', 'ADMIN')");
            }

            // Create Dummy User for Global Chat (Fixes Global Clear bug)
            PreparedStatement checkGlobal = conn.prepareStatement("SELECT id FROM users WHERE username = '__GLOBAL__'");
            if (!checkGlobal.executeQuery().next()) {
                conn.createStatement().executeUpdate(
                        "INSERT INTO users (username, password_hash, salt, role) VALUES ('__GLOBAL__', 'SYS', 'SYS', 'SYSTEM')");
            }

        } catch (SQLException ignored) {}
    }

    private static Connection getConnection() throws SQLException {
        return DriverManager.getConnection(FULL_URL, USER, PASS);
    }

    // --- AUTHENTICATION ---
    public static boolean registerUser(String username, String password) {
        String salt = generateSalt();
        String hash = hashPassword(password, salt);
        String sql = "INSERT INTO users (username, password_hash, salt) VALUES (?, ?, ?)";
        try (Connection conn = getConnection(); PreparedStatement pstmt = conn.prepareStatement(sql)) {
            pstmt.setString(1, username);
            pstmt.setString(2, hash);
            pstmt.setString(3, salt);
            pstmt.executeUpdate();
            return true;
        } catch (SQLException e) { return false; }
    }

    public static boolean loginUser(String username, String password) {
        String sql = "SELECT password_hash, salt FROM users WHERE username = ?";
        try (Connection conn = getConnection(); PreparedStatement pstmt = conn.prepareStatement(sql)) {
            pstmt.setString(1, username);
            ResultSet rs = pstmt.executeQuery();
            if (rs.next()) {
                return rs.getString("password_hash").equals(hashPassword(password, rs.getString("salt")));
            }
        } catch (SQLException e) { e.printStackTrace(); }
        return false;
    }

    // --- MESSAGING ---

    // Returns ID so we can send MSG_SYNC to client
    public static long saveMessage(String sender, String recipient, String content) {
        long generatedId = -1;
        String sql = "INSERT INTO messages (sender_id, recipient_id, content) VALUES (" +
                "(SELECT id FROM users WHERE username=?), " +
                "(SELECT id FROM users WHERE username=?), ?)";

        if (recipient.equalsIgnoreCase("Global")) {
            sql = "INSERT INTO messages (sender_id, recipient_id, content) VALUES (" +
                    "(SELECT id FROM users WHERE username=?), NULL, ?)";
        }

        try (Connection conn = getConnection();
             PreparedStatement pstmt = conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {

            pstmt.setString(1, sender);
            if (!recipient.equalsIgnoreCase("Global")) {
                pstmt.setString(2, recipient);
                pstmt.setString(3, content);
            } else {
                pstmt.setString(2, content);
            }

            int affectedRows = pstmt.executeUpdate();
            if (affectedRows > 0) {
                try (ResultSet rs = pstmt.getGeneratedKeys()) {
                    if (rs.next()) generatedId = rs.getLong(1);
                }
            }
        } catch (SQLException e) { e.printStackTrace(); }
        return generatedId;
    }

    // Returns ID so we can send MSG_SYNC for AI messages
    public static long saveAIMessage(String username, String content, boolean isUserSent) {
        long generatedId = -1;
        String sql = "INSERT INTO ai_chat_logs (user_id, sender_type, content) " +
                "VALUES ((SELECT id FROM users WHERE username=?), ?, ?)";

        try (Connection conn = getConnection();
             PreparedStatement pstmt = conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            pstmt.setString(1, username);
            pstmt.setString(2, isUserSent ? "USER" : "AI");
            pstmt.setString(3, content);

            int affected = pstmt.executeUpdate();
            if (affected > 0) {
                try (ResultSet rs = pstmt.getGeneratedKeys()) {
                    if (rs.next()) generatedId = rs.getLong(1);
                }
            }
        } catch (SQLException e) { e.printStackTrace(); }
        return generatedId;
    }

    public static void saveFileTransfer(String sender, String recipient, String fileName, long size) {
        String sql = "INSERT INTO file_transfers (sender_id, recipient_id, file_name, file_size) VALUES (" +
                "(SELECT id FROM users WHERE username=?), (SELECT id FROM users WHERE username=?), ?, ?)";
        if (recipient.equalsIgnoreCase("Global")) {
            sql = "INSERT INTO file_transfers (sender_id, recipient_id, file_name, file_size) VALUES (" +
                    "(SELECT id FROM users WHERE username=?), NULL, ?, ?)";
        }
        try (Connection conn = getConnection(); PreparedStatement pstmt = conn.prepareStatement(sql)) {
            pstmt.setString(1, sender);
            if (!recipient.equalsIgnoreCase("Global")) pstmt.setString(2, recipient);
            pstmt.setString(2 + (recipient.equalsIgnoreCase("Global")?0:1), fileName);
            pstmt.setLong(3 + (recipient.equalsIgnoreCase("Global")?0:1), size);
            pstmt.executeUpdate();
        } catch (SQLException e) { e.printStackTrace(); }
    }

    // --- DELETION ---
    // UPDATED: Now handles both Human (Soft Delete) and AI (Hard Delete)
    public static void deleteMessageForMe(String username, long messageId, String type) {
        if (type.equalsIgnoreCase("AI")) {
            // --- PATH A: AI Message ---
            // Since AI chats are private, we can just delete the row entirely.
            // This avoids the Foreign Key error in deletion_logs.
            String sql = "DELETE FROM ai_chat_logs WHERE id = ? AND user_id = (SELECT id FROM users WHERE username=?)";

            try (Connection conn = getConnection(); PreparedStatement pstmt = conn.prepareStatement(sql)) {
                pstmt.setLong(1, messageId);
                pstmt.setString(2, username);
                pstmt.executeUpdate();
                System.out.println("DEBUG: Deleted AI Message ID " + messageId);
            } catch (SQLException e) { e.printStackTrace(); }

        } else {
            // --- PATH B: Regular Message ---
            // Use the existing Soft Delete logic (hides it, doesn't erase it)
            String sql = "INSERT IGNORE INTO deletion_logs (user_id, message_id) VALUES ((SELECT id FROM users WHERE username=?), ?)";

            try (Connection conn = getConnection(); PreparedStatement pstmt = conn.prepareStatement(sql)) {
                pstmt.setString(1, username);
                pstmt.setLong(2, messageId);
                pstmt.executeUpdate();
                System.out.println("DEBUG: Soft deleted Human Message ID " + messageId);
            } catch (SQLException e) { e.printStackTrace(); }
        }
    }

    public static String deleteMessageForEveryone(String username, long messageId) {
        // TRY 1: Delete from HUMAN Messages
        String checkSql = "SELECT u.username, m.sent_at FROM messages m JOIN users u ON m.sender_id = u.id WHERE m.id = ?";
        try (Connection conn = getConnection(); PreparedStatement pstmt = conn.prepareStatement(checkSql)) {
            pstmt.setLong(1, messageId);
            ResultSet rs = pstmt.executeQuery();
            if (rs.next()) {
                if (!rs.getString("username").equalsIgnoreCase(username)) return "You can only delete your own messages.";
                // Soft Delete
                try (PreparedStatement update = conn.prepareStatement("UPDATE messages SET is_revoked = TRUE WHERE id = ?")) {
                    update.setLong(1, messageId);
                    update.executeUpdate();
                    return "SUCCESS";
                }
            }
        } catch (SQLException e) { return "DB Error"; }

        // TRY 2: Delete from AI Messages
        String aiSql = "DELETE FROM ai_chat_logs WHERE id = ? AND user_id = (SELECT id FROM users WHERE username=?)";
        try (Connection conn = getConnection(); PreparedStatement pstmt = conn.prepareStatement(aiSql)) {
            pstmt.setLong(1, messageId);
            pstmt.setString(2, username);
            int rows = pstmt.executeUpdate();
            if (rows > 0) return "SUCCESS";
        } catch (SQLException e) { return "DB Error"; }

        return "Message not found.";
    }

    // --- CLEAR CHAT LOGIC ---
    public static void clearChat(String username, String otherPerson) {
        String sql;
        String target = otherPerson;

        // If Global, use the Marker User ID
        if (otherPerson.equalsIgnoreCase("Global")) {
            target = "__GLOBAL__";
        }

        sql = "INSERT INTO chat_clears (user_id, other_user_id, cleared_at) " +
                "VALUES ((SELECT id FROM users WHERE username=?), (SELECT id FROM users WHERE username=?), NOW()) " +
                "ON DUPLICATE KEY UPDATE cleared_at = NOW()";

        try (Connection conn = getConnection(); PreparedStatement pstmt = conn.prepareStatement(sql)) {
            pstmt.setString(1, username);
            pstmt.setString(2, target);
            pstmt.executeUpdate();
        } catch (SQLException e) { e.printStackTrace(); }
    }

    public static void clearAIHistory(String username) {
        String sql = "DELETE FROM ai_chat_logs WHERE user_id = (SELECT id FROM users WHERE username=?)";
        try (Connection conn = getConnection(); PreparedStatement pstmt = conn.prepareStatement(sql)) {
            pstmt.setString(1, username);
            pstmt.executeUpdate();
        } catch (SQLException e) { e.printStackTrace(); }
    }

    // --- HISTORY LOGIC ---
    public static List<String> getAllHistory(String username) {
        List<String> history = new ArrayList<>();

        String sql = "SELECT m.id, u_s.username AS sender, u_r.username AS recipient, m.content, m.sent_at, m.is_revoked " +
                "FROM messages m " +
                "JOIN users u_s ON m.sender_id = u_s.id " +
                "LEFT JOIN users u_r ON m.recipient_id = u_r.id " +

                // JOIN CHAT_CLEARS: Check Private OR Global (__GLOBAL__)
                "LEFT JOIN chat_clears cc ON cc.user_id = (SELECT id FROM users WHERE username=?) " +
                "AND cc.other_user_id = ( " +
                "    CASE " +
                "        WHEN m.recipient_id IS NULL THEN (SELECT id FROM users WHERE username='__GLOBAL__') " +
                "        WHEN u_s.username = ? THEN m.recipient_id " +
                "        ELSE m.sender_id " +
                "    END " +
                ") " +

                "WHERE (u_s.username = ? OR u_r.username = ? OR m.recipient_id IS NULL) " +
                "AND m.id NOT IN (SELECT message_id FROM deletion_logs WHERE user_id = (SELECT id FROM users WHERE username=?)) " +
                "AND m.sent_at > IFNULL(cc.cleared_at, '1970-01-01') " +
                "ORDER BY m.sent_at ASC";

        try (Connection conn = getConnection(); PreparedStatement pstmt = conn.prepareStatement(sql)) {
            pstmt.setString(1, username);
            pstmt.setString(2, username);
            pstmt.setString(3, username);
            pstmt.setString(4, username);
            pstmt.setString(5, username);

            ResultSet rs = pstmt.executeQuery();
            while (rs.next()) {
                long id = rs.getLong("id");
                String sender = rs.getString("sender");
                String recipient = rs.getString("recipient");
                if (recipient == null) recipient = "Global";

                String content = rs.getBoolean("is_revoked") ? "🚫 This message was deleted" : rs.getString("content");
                String time = rs.getTimestamp("sent_at").toLocalDateTime().format(java.time.format.DateTimeFormatter.ofPattern("hh:mm a"));

                history.add("HISTORY|" + id + "|" + sender + "|" + recipient + "|" + time + "|" + content);
            }
        } catch (SQLException e) { e.printStackTrace(); }
        return history;
    }

    public static List<String> getAIHistory(String username) {
        List<String> history = new ArrayList<>();
        String sql = "SELECT id, sender_type, content, sent_at FROM ai_chat_logs " +
                "WHERE user_id = (SELECT id FROM users WHERE username=?) " +
                "ORDER BY sent_at ASC";

        try (Connection conn = getConnection(); PreparedStatement pstmt = conn.prepareStatement(sql)) {
            pstmt.setString(1, username);
            ResultSet rs = pstmt.executeQuery();

            while (rs.next()) {
                long id = rs.getLong("id"); // Get ID for Deletion
                String type = rs.getString("sender_type");
                String content = rs.getString("content");
                String time = rs.getTimestamp("sent_at").toLocalDateTime()
                        .format(java.time.format.DateTimeFormatter.ofPattern("hh:mm a"));

                String senderDisplay = type.equals("USER") ? username : "Vellum AI";
                history.add("AI_HISTORY|" + id + "|" + senderDisplay + "|" + time + "|" + content);
            }
        } catch (SQLException e) { e.printStackTrace(); }
        return history;
    }

    private static String generateSalt() {
        byte[] salt = new byte[16];
        new SecureRandom().nextBytes(salt);
        return Base64.getEncoder().encodeToString(salt);
    }
    private static String hashPassword(String password, String salt) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            md.update(Base64.getDecoder().decode(salt));
            return Base64.getEncoder().encodeToString(md.digest(password.getBytes()));
        } catch (Exception e) { throw new RuntimeException(e); }
    }
}