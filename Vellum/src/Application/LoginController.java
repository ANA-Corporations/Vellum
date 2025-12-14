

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
    @FXML private ProgressIndicator loadingSpinner;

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
        statusLabel.setStyle("-fx-text-fill: #f39c12;"); // Orange color for scanning

        // 2. Background mein Server Dhoondo (Auto Discovery)
        NetworkDiscoveryManager.findServer(new NetworkDiscoveryManager.DiscoveryListener() {
            @Override
            public void onServerFound(String ipAddress) {
                // Note: Yeh code Background Thread par chal raha hai
                try {
                    // Client initialize karo
                    client = new Client(
                            msg -> Platform.runLater(() -> handleServerResponse(msg)),
                            null
                    );

                    // Connect karo (Ye blocking hai, isliye background thread par hi rehne do)
                    client.connect(ipAddress, CHAT_PORT, FILE_PORT);

                    // 3. UI Update (Success) - Wapis UI Thread par
                    Platform.runLater(() -> {
                        statusLabel.setStyle("-fx-text-fill: #2ecc71;"); // Green
                        statusLabel.setText("Connected to " + ipAddress);
                        loadingSpinner.setVisible(false);
                        toggleControls(false); // Ab user type kar sakta hai

                        // Focus user field par le aao
                        userField.requestFocus();
                    });

                } catch (IOException e) {
                    // Agar IP mil gayi par connect nahi hua
                    Platform.runLater(() -> showConnectionError("Server found but connect failed."));
                }
            }

            @Override
            public void onScanFailed(String reason) {
                // UI Update (Failure)
                Platform.runLater(() -> showConnectionError(reason));
            }
        });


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
    }

    //Error handling helper
    private void showConnectionError(String msg) {
        statusLabel.setStyle("-fx-text-fill: #e74c3c;"); // Red
        statusLabel.setText("Offline: " + msg);
        loadingSpinner.setVisible(false);
        toggleControls(true); // Inputs locked rakhne hain agar connect nahi hua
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
        try {
            FXMLLoader loader = new FXMLLoader(getClass().getResource("ChatUI.fxml"));
            Stage stage = (Stage) loginBtn.getScene().getWindow();
            Scene scene = new Scene(loader.load());

            // PASS THE CONNECTED CLIENT TO THE MAIN CHAT
            ChatController chatCtrl = loader.getController();
            chatCtrl.setAuthenticatedClient(client, username,p);

            stage.setScene(scene);
            stage.centerOnScreen();
            stage.setTitle("Vellum - Logged in as " + username);
        } catch (IOException e) {
            e.printStackTrace();
        }
    }

    private void toggleControls(boolean disable) {
        userField.setDisable(disable);
        passField.setDisable(disable);
        loginBtn.setDisable(disable);
        regBtn.setDisable(disable);
    }
}