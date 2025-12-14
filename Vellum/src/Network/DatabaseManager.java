import java.sql.*;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;

public class DatabaseManager {

    /**
     * Database Connection Configuration
     * <p>
     * This section defines the static constants required to establish a JDBC connection
     * to the local MySQL server. It constructs the full connection string with
     * necessary parameters for SSL, authentication, and timezone handling.
     * </p>
     *
     * <ul>
     * <li><b>Target Database:</b> MySQL (localhost:3306)</li>
     * <li><b>Database Name:</b> Vellum_DataBase</li>
     * <li><b>Timezone:</b> Asia/Karachi</li>
     * </ul>
     */

    private static final String BASE_URL = "jdbc:mysql://localhost:3306/";
    private static final String DB_NAME = "Vellum_DataBase";
    private static final String FULL_URL = BASE_URL + DB_NAME + "?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=Asia/Karachi";
    private static final String USER = "root";
    private static final String PASS = "root";

    /**
     * Initializes the Database Infrastructure.
     * <p>
     * This method establishes a temporary connection to the MySQL server root to ensure
     * the target database exists. If the database named {@code Vellum_DataBase} is missing,
     * it is automatically created.
     * </p>
     *
     * <p><b>Technical Note:</b> This method connects using {@code BASE_URL} (server only)
     * rather than {@code FULL_URL} because the specific database may not exist yet,
     * which would cause a connection failure if used initially.</p>
     *
     * @throws SQLException if a database access error occurs or the server is unreachable.

     * Initializes the Database Schema and Default Data.
     * <p>
     * This method executes a series of DDL (Data Definition Language) statements to create
     * the necessary tables for the application if they do not already exist. It ensures
     * the database structure is ready for:
     * <ul>
     * <li>User Authentication (Users, Passwords, Salts)</li>
     * <li>Messaging (Text, Files, AI logs)</li>
     * <li>Privacy Features (Message Revocation, Local Deletion, Chat Clearing)</li>
     * </ul>
     * </p>
     * <p>
     * After creating tables, it invokes {@code createSystemUser} to seed essential
     * administrative accounts required for system logic.
     * </p>
     *
     * @throws SQLException if a database access error occurs.
     */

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

    /**
     * Seeds the database with essential System Accounts.
     * <p>
     * This method ensures that required non-human accounts exist in the {@code users} table.
     * These accounts are critical for application logic and must be present before the app starts.
     * </p>
     *
     * <p><b>Accounts Created:</b></p>
     * <ul>
     * <li><b>Server (ADMIN):</b> Represents the system itself. Used for sending broadcast announcements
     * or system alerts that do not come from a specific human user.</li>
     * <li><b>__GLOBAL__ (SYSTEM):</b> A phantom user ID that represents the "Global Chat Room".
     * This is required to support features like "Clear Chat" for the global channel,
     * which relies on a valid Recipient ID in the database schema.</li>
     * </ul>
     *
     * @param conn The active database connection used to execute the checks and inserts.
     */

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

/** Establishes a connection to the specific Application Database.
            * <p>
 * This private helper method acts as a factory for database connections.
            * Unlike the initialization logic which connects to the server root, this method
 * connects directly to the specific database defined in {@code FULL_URL}.
            * </p>
            *
            * <p><b>Usage Note:</b> It creates a new {@link Connection} object every time it is called.
            * The caller is responsible for closing this connection (preferably using try-with-resources)
 * to prevent resource leaks.
            * </p>
            *
            * @return A valid, open {@link Connection} object to the 'Vellum_DataBase'.
            * @throws SQLException if the database URL is incorrect, the server is down, or credentials fail.
            */

    private static Connection getConnection() throws SQLException {
        return DriverManager.getConnection(FULL_URL, USER, PASS);
    }

    /**
     * Registers a new user in the database with secure credential storage.
     * <p>
     * This method handles the creation of a new account by:
     * <ol>
     * <li>Generating a unique cryptographic <b>salt</b> for the user.</li>
     * <li><b>Hashing</b> the raw password combined with the salt.</li>
     * <li>Storing the username, derived hash, and salt in the database.</li>
     * </ol>
     * </p>
     *
     * <p><b>Security Note:</b> Raw passwords are never stored. This protects user data
     * even if the database is compromised. To verify a login later, the system must
     * retrieve the stored salt and re-hash the input password to see if it matches the stored hash.
     * </p>
     *
     * @param username The desired unique username.
     * @param password The raw password (plaintext) provided by the user.
     * @return {@code true} if registration is successful; {@code false} if the username is already taken or a database error occurs.
     */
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

    /**
     * Authenticates a user against the stored credentials.
     * <p>
     * This method verifies the user's identity using a secure "Re-Hashing" strategy:
     * <ol>
     * <li>It retrieves the stored <b>salt</b> and <b>password hash</b> for the given username.</li>
     * <li>It applies the retrieved salt to the provided input password using the same hashing algorithm.</li>
     * <li>It compares the newly generated hash with the stored hash from the database.</li>
     * </ol>
     * </p>
     *
     * <p><b>Security Note:</b> The database never sees the plaintext password in the SQL query.
     * The comparison happens inside the Java application, ensuring that raw passwords are never
     * transmitted in the query parameters.
     * </p>
     *
     * @param username The username attempting to log in.
     * @param password The plaintext password provided by the user.
     * @return {@code true} if the password is correct; {@code false} if the user is not found or the password doesn't match.
     */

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

    /**
     * Persists a chat message to the database.
     * <p>
     * This method handles the logic for storing both <b>Private</b> and <b>Global</b> messages.
     * It dynamically resolves the User IDs from the provided Usernames using sub-queries,
     * eliminating the need for separate database lookups prior to insertion.
     * </p>
     *
     * <p><b>Logic Flow:</b></p>
     * <ul>
     * <li><b>Private Chat:</b> Maps {@code sender} -> {@code sender_id} and {@code recipient} -> {@code recipient_id}.</li>
     * <li><b>Global Chat:</b> If recipient is "Global", the {@code recipient_id} is set to {@code NULL}
     * to indicate a broadcast message visible to everyone.</li>
     * </ul>
     *
     * @param sender The username of the person sending the message.
     * @param recipient The username of the target user, or "Global" for public chat.
     * @param content The actual text content of the message.
     * @return The database Primary Key (ID) of the newly created message, or {@code -1} if the operation failed.
     */

    // --- MESSAGING ---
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

    /**
     * Persists an entry in the AI conversation history.
     * <p>
     * This method records interactions between a human user and the AI assistant.
     * Unlike standard messages, these are stored in the {@code ai_chat_logs} table to keep
     * them separate from human-to-human conversation history.
     * </p>
     *
     * <p><b>Sender Logic:</b>
     * The {@code isUserSent} flag determines the {@code sender_type} ENUM:
     * <ul>
     * <li>{@code true} -> <b>'USER'</b> (The human asking a question)</li>
     * <li>{@code false} -> <b>'AI'</b> (The bot's response)</li>
     * </ul>
     * </p>
     *
     * @param username The username of the human involved in the conversation.
     * @param content The text content of the message.
     * @param isUserSent {@code true} if the message is from the human; {@code false} if it is from the AI.
     * @return The primary key (ID) of the new log entry, used for real-time synchronization.
     */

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


    /**
     * Records metadata for a file transfer in the database.
     * <p>
     * This method logs the details of a file shared between users (or sent to Global chat).
     * <b>Important:</b> This does not store the actual file content (BLOB). It only saves
     * reference data (Name, Size, Sender, Recipient) so the chat history can display a
     * "Download File" bubble later.
     * </p>
     *
     * <p><b>Dynamic Logic:</b>
     * The method automatically adjusts the SQL parameters to handle both Private transfers
     * (specific recipient) and Global transfers (broadcasts with {@code NULL} recipient).
     * </p>
     *
     * @param sender The username of the file uploader.
     * @param recipient The username of the receiver, or "Global".
     * @param fileName The name of the file (e.g., "homework.pdf").
     * @param size The size of the file in bytes.
     */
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


    /**
     * Hides or removes a message for the specific user only.
     * <p>
     * This method handles the "Delete for Me" functionality using two different strategies
     * based on the message source:
     * </p>
     *
     * <ul>
     * <li><b>AI Messages (Hard Delete):</b> Since AI conversations are private and isolated
     * to the user, the record is physically removed from the {@code ai_chat_logs} table.</li>
     *
     * <li><b>Human Messages (Soft Delete):</b> Since human messages are shared history,
     * we cannot physically delete the row (or the other person would lose it too).
     * Instead, we insert a record into the {@code deletion_logs} table. When loading chat
     * history later, the system checks this log to "filter out" hidden messages.</li>
     * </ul>
     *
     * @param username The user requesting the deletion.
     * @param messageId The primary key ID of the message to be hidden/deleted.
     * @param type The category of message (e.g., "AI" for bot chats, otherwise null/standard).
     */
    // --- DELETION ---
        public static void deleteMessageForMe(String username, long messageId, String type) {
        // Check if the client said this is an AI chat message
        if (type != null && type.equalsIgnoreCase("AI")) {
            /** --- PATH A: AI CHAT (Hard Delete)
            * This works for BOTH your questions and the AI's answers
            *because both are stored in 'ai_chat_logs' linked to your user_id.
            */
            String sql = "DELETE FROM ai_chat_logs WHERE id = ? AND user_id = (SELECT id FROM users WHERE username=?)";

            try (Connection conn = getConnection(); PreparedStatement pstmt = conn.prepareStatement(sql)) {
                pstmt.setLong(1, messageId);
                pstmt.setString(2, username);
                pstmt.executeUpdate();
                System.out.println("DEBUG: Deleted AI Log ID: " + messageId);
            } catch (SQLException e) { e.printStackTrace(); }

        } else {
            // --- PATH B: HUMAN CHAT (Soft Delete) ---
            String sql = "INSERT IGNORE INTO deletion_logs (user_id, message_id) VALUES ((SELECT id FROM users WHERE username=?), ?)";

            try (Connection conn = getConnection(); PreparedStatement pstmt = conn.prepareStatement(sql)) {
                pstmt.setString(1, username);
                pstmt.setLong(2, messageId);
                pstmt.executeUpdate();
                // System.out.println("DEBUG: Soft Deleted Human Msg ID: " + messageId);
            } catch (SQLException e) { e.printStackTrace(); }
        }
    }

    /**
     * Revokes a message globally so it is hidden for all participants.
     * <p>
     * This method attempts to locate and remove a message from either the Human chat history
     * or the AI conversation logs. It enforces strict ownership validation to prevent users
     * from deleting messages they did not send.
     * </p>
     *
     * <p><b>Deletion Strategy:</b></p>
     * <ul>
     * <li><b>Human Messages:</b> Uses a <b>Soft Delete</b> strategy. The row remains in the database
     * but the {@code is_revoked} flag is set to TRUE. This allows the UI to display a
     * "This message was deleted" placeholder instead of the original text.</li>
     * <li><b>AI Messages:</b> Uses a <b>Hard Delete</b> strategy. Since AI chats are private
     * to the user, the record is permanently removed to free up space.</li>
     * </ul>
     *
     * @param username The user attempting the deletion.
     * @param messageId The ID of the message to revoke.
     * @return A status string: "SUCCESS", "DB Error", "Message not found", or a permission error message.
     */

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

    /**
     * Clears the chat history view for the current user.
     * <p>
     * This method does <b>not</b> delete messages from the database. Instead, it sets a
     * "Time Checkpoint" for the conversation. Any messages sent <i>before</i> this timestamp
     * will be hidden from the user's view when the chat reloads.
     * </p>
     *
     * <p><b>Global Chat Handling:</b>
     * Since "Global" is not a real user, the method maps it to the system dummy account
     * {@code __GLOBAL__} to maintain a valid relationship in the database table.
     * </p>
     *
     * <p><b>Upsert Logic:</b>
     * Uses {@code ON DUPLICATE KEY UPDATE} to ensure that if the user clears the chat multiple
     * times, we simply update the timestamp of the existing record rather than creating duplicates.
     * </p>
     *
     * @param username The user performing the clear action.
     * @param otherPerson The username of the chat partner (or "Global").
     */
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

    /**
     * Permanently deletes the entire AI conversation history for a specific user.* <p>
    * Unlike human chat history (which uses timestamps to hide messages), this method performs
    * a <b>Hard Delete</b>. It physically removes every row in the {@code ai_chat_logs} table
    * associated with the user.
    * </p>
    * <p><b>Reasoning:</b>
    * AI conversations are private and not shared with any other user. Therefore, there is
    * no need to preserve the data for a "recipient." Deleting the data frees up database
    * storage and ensures total privacy.
    * </p>
    *
    * @param username The user requesting to wipe their AI chat logs.
    */

    public static void clearAIHistory(String username) {
        String sql = "DELETE FROM ai_chat_logs WHERE user_id = (SELECT id FROM users WHERE username=?)";
        try (Connection conn = getConnection(); PreparedStatement pstmt = conn.prepareStatement(sql)) {
            pstmt.setString(1, username);
            pstmt.executeUpdate();
        } catch (SQLException e) { e.printStackTrace(); }
    }

    /**
     * Retrieves the complete chat history for a user.
     * <p>
     * This method executes a complex SQL query to fetch, filter, and format all messages
     * relevant to the user (Private Chats sent/received + Global Chat). It automatically
     * applies all privacy and moderation layers in a single pass.
     * </p>
     *
     * <p><b>Features Handled:</b></p>
     * <ul>
     * <li><b>Scope:</b> Fetches both Private messages (where user is Sender or Recipient) and Global messages.</li>
     * <li><b>Delete for Me:</b> Filters out messages found in {@code deletion_logs}.</li>
     * <li><b>Clear Chat:</b> Hides messages sent before the timestamp found in {@code chat_clears}.</li>
     * <li><b>Revocation:</b> Replaces content with a "Deleted" placeholder if {@code is_revoked} is true.</li>
     * <li><b>Global Logic:</b> Dynamically maps Global messages to the {@code __GLOBAL__} system user for clear-chat logic.</li>
     * </ul>
     *
     * @param username The user requesting their chat history.
     * @return A list of raw protocol strings (e.g., "HISTORY|501|Bob|Alice|10:00 AM|Hello") ready to be sent to the client.
     */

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
                //🚫
                String content = rs.getBoolean("is_revoked") ? "\\uD83D\\uDEAB This message was deleted" : rs.getString("content");
                String time = rs.getTimestamp("sent_at").toLocalDateTime().format(java.time.format.DateTimeFormatter.ofPattern("hh:mm a"));

                history.add("HISTORY|" + id + "|" + sender + "|" + recipient + "|" + time + "|" + content);
            }
        } catch (SQLException e) { e.printStackTrace(); }
        return history;
    }

    /**
     * Retrieves the full conversation history between a user and the AI assistant.
     * <p>
     * This method fetches all records from the {@code ai_chat_logs} table for the specified user.
     * It is used to repopulate the AI chat window when the user logs back in or switches tabs.
     * </p>
     *
     * <p><b>Ordering:</b>
     * Results are sorted by {@code sent_at ASC} (Ascending), meaning the oldest messages appear
     * at the top and the newest at the bottom, mimicking a natural conversation flow.
     * </p>
     *
     * <p><b>Protocol Format:</b>
     * The returned strings use the {@code AI_HISTORY} prefix to distinguish them from human chats
     * when processed by the client application.
     * </p>
     *
     * @param username The user whose AI logs are being requested.
     * @return A list of formatted protocol strings (e.g., "AI_HISTORY|105|Vellum AI|12:00 PM|Hello!").
     */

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
    /**
     * Generates a cryptographically strong random value (Salt).
     * <p>
     * This method uses {@link java.security.SecureRandom} to generate 16 bytes of
     * pure random noise. This noise is then converted into a Base64 string so it
     * can be easily stored in the database's VARCHAR column.
     * </p>
     *
     * <p><b>Security Purpose:</b>
     * The salt is essential to prevent "Rainbow Table" attacks. By appending this
     * random value to a user's password before hashing, we ensure that even if two
     * users have the same password (e.g., "password123"), their final stored hashes
     * will be completely different.
     * </p>
     *
     * @return A 24-character Base64 encoded string representing 128 bits of entropy.
     */
    private static String generateSalt() {
        byte[] salt = new byte[16];
        new SecureRandom().nextBytes(salt);
        return Base64.getEncoder().encodeToString(salt);
    }

    /**
     * transformation of a plaintext password into a secure cryptographic hash.
     * <p>
     * This method utilizes the <b>SHA-256</b> (Secure Hash Algorithm 256-bit) to scramble
     * the user's password. It incorporates the provided {@code salt} into the hashing process
     * to ensure uniqueness.
     * </p>
     *
     * <p><b>Process Flow:</b>
     * <ol>
     * <li>Initialize the SHA-256 digest engine.</li>
     * <li>Decode the Base64 salt back into raw bytes and feed it to the engine.</li>
     * <li>Feed the password bytes to the engine and perform the final hashing.</li>
     * <li>Encode the resulting raw hash bytes back into a Base64 string for database storage.</li>
     * </ol>
     * </p>
     *
     * @param password The raw, plaintext password entered by the user.
     * @param salt The unique random salt string associated with this user.
     * @return A Base64-encoded string representing the final hashed password.
     * @throws RuntimeException If the SHA-256 algorithm is not available in the Java environment.
     */
    private static String hashPassword(String password, String salt) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            md.update(Base64.getDecoder().decode(salt));
            return Base64.getEncoder().encodeToString(md.digest(password.getBytes()));
        } catch (Exception e) { throw new RuntimeException(e); }
    }
}