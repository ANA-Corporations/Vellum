

import javafx.application.Platform;
import javafx.fxml.FXML;
import javafx.fxml.FXMLLoader;
import javafx.scene.Scene;
import javafx.scene.control.*;
import javafx.stage.Stage;
import javafx.scene.input.KeyCode;
import java.io.IOException;


public class LoginController {

    @FXML private TextField userField;
    @FXML private PasswordField passField;
    @FXML private Label statusLabel;
    @FXML private Button loginBtn;
    @FXML private Button regBtn;
    @FXML private Button reconnectButton;
    @FXML private ProgressIndicator loadingSpinner;


    @FXML private javafx.scene.layout.StackPane root;

    private Client client;
    String u;
    String p;

    // Constants for Ports (Magic numbers avoid karne ke liye)
    private static final int CHAT_PORT = 19239;
    private static final int FILE_PORT = 5000;

    // Connect to server immediately when window opens
    @FXML
    public void initialize() {
        // 1. Shuru mein controls disable kar do taaki user connect hone se pehle click na kare
        toggleControls(true);
        loadingSpinner.setVisible(true);
        statusLabel.setText("Scanning for Server...");
        statusLabel.setStyle("-fx-text-fill: #2ecc71;;"); // Green color for scanning

        startNetworkScan();

        // --- YE CODE ADD KAREIN (ENTER KEY LOGIC) ---

        // 1. Agar User Field mein Enter dabaya:
        userField.setOnKeyPressed(event -> {
            if (event.getCode() == KeyCode.ENTER) {
                handleLogin();
            }
        });

        // 2. Agar Password Field mein Enter dabaya:
        passField.setOnKeyPressed(event -> {
            if (event.getCode() == KeyCode.ENTER) {
                handleLogin();
            }
        });

        // --- STARTUP FADE-IN
        root.setOpacity(0);

        // 1 second (1000ms)
        javafx.animation.FadeTransition fadeIn = new javafx.animation.FadeTransition(javafx.util.Duration.seconds(1.0), root);
        fadeIn.setFromValue(0.0);
        fadeIn.setToValue(1.0);
        fadeIn.play();
    }

    @FXML
    private void handleLogin() {
        u = userField.getText().trim();
        p = passField.getText().trim();
        if(u.isEmpty() || p.isEmpty()) { statusLabel.setText("Fields cannot be empty"); return; }

        sendAuth("LOGIN", u, p);
    }

    @FXML
    private void handleRegister() {
        u = userField.getText().trim();
        p = passField.getText().trim();
        if(u.isEmpty() || p.isEmpty()) { statusLabel.setText("Fields cannot be empty"); return; }

        sendAuth("REGISTER", u, p);
    }

    private void sendAuth(String type, String u, String p) {

        // Check if client is actually connected
        if (client == null) {
            statusLabel.setText("Not connected to server!");
            return;
        }

        toggleControls(true); // Lock UI
        loadingSpinner.setVisible(true);
        statusLabel.setText("Processing...");

        try {
            // Protocol: AUTH|TYPE|USER|PASS
            client.sendMessage("AUTH|" + type + "|" + u + "|" + p);
        } catch (IOException e) {
            statusLabel.setText("Network Error");
            toggleControls(false);
            loadingSpinner.setVisible(false);
        }
    }

    private void handleServerResponse(String msg) {
        // Stop Spinner
        loadingSpinner.setVisible(false);

        if (msg.startsWith("LOGIN_SUCCESS")) {
            // TRANSITION TO CHAT
            String username = msg.split("\\|")[1];
            openChatWindow(username);
        }
        else if (msg.startsWith("REG_SUCCESS")) {
            statusLabel.setStyle("-fx-text-fill: #2ecc71;");
            statusLabel.setText("Registration Successful! Please Login.");
            toggleControls(false); // Unlock UI so they can click Login
        }
        else if (msg.startsWith("AUTH_FAIL")) {
            statusLabel.setStyle("-fx-text-fill: #e74c3c;");
            statusLabel.setText(msg.split("\\|")[1]); // Show Error reason
            toggleControls(false);
        }
    }

    private void openChatWindow(String username) {

        javafx.scene.Node loginRoot = loginBtn.getScene().getRoot();

        // 2. FADE OUT ANIMATION
        // Duration: 300 milliseconds
        javafx.animation.FadeTransition fadeOut = new javafx.animation.FadeTransition(javafx.util.Duration.millis(30), loginRoot);
        fadeOut.setFromValue(1.0); // Full Visible
        fadeOut.setToValue(0.0);   // Invisible

        fadeOut.setOnFinished(e -> {

            try {
                FXMLLoader loader = new FXMLLoader(getClass().getResource("ChatUI.fxml"));
                javafx.scene.Parent chatRoot = loader.load();

                ChatController chatCtrl = loader.getController();
                chatCtrl.setAuthenticatedClient(client, username, p);

                Stage stage = (Stage) loginBtn.getScene().getWindow();
                Scene chatScene = new Scene(chatRoot);


                chatRoot.setOpacity(0);


                stage.setScene(chatScene);
                stage.setTitle("Vellum - Logged in as " + username);

                // 3. FADE IN ANIMATION
                javafx.animation.FadeTransition fadeIn = new javafx.animation.FadeTransition(javafx.util.Duration.millis(500), chatRoot);
                fadeIn.setFromValue(0.0);
                fadeIn.setToValue(1.0);
                fadeIn.play();

            } catch (IOException ex) {
                ex.printStackTrace();
            }
        });


        fadeOut.play();
    }

    private void toggleControls(boolean disable) {
        userField.setDisable(disable);
        passField.setDisable(disable);
        loginBtn.setDisable(disable);
        regBtn.setDisable(disable);
    }

    /**
     * Initiates the network server discovery process and manages the UI state during scanning.
     */
    @FXML
    private void startNetworkScan() {
        // UI ko lock karo aur status dikhao
        toggleControls(true);
        if(reconnectButton != null) {
            reconnectButton.setDisable(true); // Disable while scanning
            reconnectButton.setVisible(false);
        }
        loadingSpinner.setVisible(true);
        statusLabel.setText("Scanning for Server...");
        statusLabel.setStyle("-fx-text-fill: #2ecc71;");

        NetworkDiscoveryManager.findServer(new NetworkDiscoveryManager.DiscoveryListener() {
            @Override
            public void onServerFound(String ipAddress) {
                try {
                    // Client initialize karo (Agar pehle se connected nahi hai)
                    if (client == null || !client.isConnected()) {
                        client =  new Client(
                                msg -> Platform.runLater(() -> handleServerResponse(msg)),
                                null
                        );
                        client.connect(ipAddress, CHAT_PORT, FILE_PORT);
                    }
                    Platform.runLater(() -> updateUIForConnection(true, ipAddress));
                    // This ensures the Connection is Successfull





                } catch (IOException e) {
                    Platform.runLater(() -> updateUIForConnection(false, "Server found but connect failed."));
                }
            }

            @Override
            public void onScanFailed(String reason) {
                Platform.runLater(() -> updateUIForConnection(false, reason));
            }
        });
    }

    /**
     * Updates the UI based on the result of the network connection attempt.
     */
    private void updateUIForConnection(boolean success, String info) {
        loadingSpinner.setVisible(false);

        boolean isConnected = false;
        if (success) {
            // --- CONNECTION SUCCESS (IP found and connected) ---
            statusLabel.setStyle("-fx-text-fill: #2ecc71;"); // Green
            if (!info.contains("Login Successful")) {
                statusLabel.setText("Connected to " + info);
            }
            isConnected = true;

            // Unlock Login Button and Hide Reconnect Button
            toggleControls(false);
            if(reconnectButton != null) reconnectButton.setVisible(false);
            userField.requestFocus();


        } else {
            // --- CONNECTION FAILED (Scan failed or Connect failed) ---
            statusLabel.setStyle("-fx-text-fill: #e74c3c;"); // Red
            statusLabel.setText("Offline: " + info);

            // Login fields lock rakho aur Reconnect button dikhao
            toggleControls(true);
            if(reconnectButton != null) {
                reconnectButton.setVisible(true);
                reconnectButton.setDisable(false); // Enable for next try
            }
        }
    }
    @FXML
    private void handleReconnect() {
        startNetworkScan();
    }

}