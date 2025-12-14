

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
    // Connect to server immediately when window opens
    @FXML
    public void initialize() {
        // Initialize Client but don't start the read threads yet
        // We will pass specific listeners for the Login Phase
        client = new Client(
                msg -> Platform.runLater(() -> handleServerResponse(msg)),
                null // No file progress needed during login
        );

        try {
            // Hardcoded IP for now (Localhost)
            client.connect("192.168.1.29", 19239, 5000);
            statusLabel.setStyle("-fx-text-fill: #2ecc71;"); // Green
            statusLabel.setText("Connected to Server.");
        } catch (IOException e) {
            statusLabel.setStyle("-fx-text-fill: #e74c3c;"); // Red
            statusLabel.setText("Server offline. Cannot connect.");
            toggleControls(true); // Disable inputs
        }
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
        toggleControls(true); // Lock UI
        loadingSpinner.setVisible(true);
        statusLabel.setText("Processing...");

        try {
            // Protocol: AUTH|TYPE|USER|PASS
            client.sendMessage("AUTH|" + type + "|" + u + "|" + p);
        } catch (IOException e) {
            statusLabel.setText("Network Error");
            toggleControls(false);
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