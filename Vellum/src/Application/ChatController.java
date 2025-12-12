import javafx.application.Platform;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.fxml.FXML;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.*;
import javafx.scene.effect.DropShadow;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.scene.text.Text;
import javafx.scene.text.TextFlow;
import javafx.stage.FileChooser;
import java.io.File;
import java.io.IOException;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.Map;
import javafx.animation.Animation;
import javafx.animation.RotateTransition;
import javafx.scene.shape.Arc;
import javafx.scene.shape.ArcType;
import javafx.scene.layout.StackPane;
import javafx.util.Duration;
import javafx.scene.control.MenuButton;
import javafx.scene.control.MenuItem;
import javafx.scene.control.ContextMenu;
import javafx.scene.layout.Priority;

public class ChatController {

    @FXML private ListView<MessageModel> messageList;
    @FXML private TextField inputField;
    @FXML private ListView<String> usersList;
    @FXML private Button sendButton;
    @FXML private Button fileButton;
    @FXML private VBox chatBarWrapper;
    @FXML Button leaveButton ;
    @FXML Button reconnectButton ;

    private ProgressBar fileProgressBar;
    private Label progressLabel;

    private Client client;
    private String myUsername;
    private boolean isLoggedIn = false;
    private String myPassword;
    // NEW: AI Mode Flags
    private boolean isAiMode = false;
    private ObservableList<MessageModel> aiHistory = FXCollections.observableArrayList();

    // Stores the list of messages for every user you talk to
    private Map<String, ObservableList<MessageModel>> chatHistory = new HashMap<>();

    @FXML
    public void initialize() {
        // 1. SETUP UI (Progress Bar - Hidden by default)
        fileProgressBar = new ProgressBar(0);
        fileProgressBar.setMaxWidth(Double.MAX_VALUE);
        fileProgressBar.setPrefHeight(10);
        fileProgressBar.setVisible(false);
        fileProgressBar.setManaged(false);

        progressLabel = new Label("");
        progressLabel.setStyle("-fx-text-fill: #b9bbbe; -fx-font-size: 10px;");
        progressLabel.setVisible(false);
        progressLabel.setManaged(false);

        chatBarWrapper.getChildren().add(0, progressLabel);
        chatBarWrapper.getChildren().add(1, fileProgressBar);

        // 2. INIT CHAT MAPS
        chatHistory.put("Global", FXCollections.observableArrayList());
        usersList.getItems().add("Global");
        usersList.getSelectionModel().select(0);
        messageList.setItems(chatHistory.get("Global"));

        setupListViews();
        setupInputHandlers();

        // --- ADD THIS BLOCK HERE ---
        // Initially hide the button (just in case FXML didn't)
        sendButton.setVisible(false);
        sendButton.setManaged(false);

        // Listen for typing
        inputField.textProperty().addListener((observable, oldValue, newValue) -> {
            boolean hasText = !newValue.trim().isEmpty();
            sendButton.setVisible(hasText);
            sendButton.setManaged(hasText);
        });

        // NOTE: We do NOT connect here anymore. We wait for LoginController.
    }

    /**
     * CALLED BY LOGINCONTROLLER: Receives the active connection and username.
     */
    public void setAuthenticatedClient(Client activeClient, String username,String password) {
        this.client = activeClient;
        this.myUsername = username;
        this.myPassword= password;
        this.isLoggedIn = true;

        // 1. Switch the Listener to THIS controller
        client.setMessageListener(msg -> Platform.runLater(() -> handleIncomingMessage(msg)));

        // 2. Pass the Progress Listener as well
        client.setProgressListener((fileName, percent) ->
                Platform.runLater(() -> updateProgress(fileName, percent))
        );

        // 3. UI Updates
        addSystemMessage("Welcome, " + username);
        updateUserList(null); // Adds "You" to the list

        try {
            client.sendMessage("/list");
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    // --- MESSAGE HANDLER ---
    private void handleIncomingMessage(String rawMessage) {
        // 1. Split by 6 to handle the new ID fields
        String[] parts = rawMessage.split("\\|", 6);

        if (parts.length < 2) return;
        String type = parts[0];

        if (type.equals("SYSTEM")) {
            if (parts.length >= 4) handleSystemCommand(parts[3]);
        }
        else if (type.equals("GLOBAL")) {
            // Live Global Message
            // FIX: Use the 4-argument constructor (Sender, Content, Time, isSelf)
            // The ID (-1) and Timestamp (Now) are added automatically by this constructor.
            addMessageToChat("Global", new MessageModel(parts[1], parts[3], parts[2], false));
        }
        else if (type.equals("PRIVATE")) {
            // Live Private Message
            String sender = parts[1];
            String time = parts[2];
            String content = parts[3];

            if (sender.equals("Vellum AI")) {
                // FIX: Use 4-arg constructor
                aiHistory.add(new MessageModel("Vellum AI", content, time, false));
                if (isAiMode) messageList.scrollTo(aiHistory.size() - 1);
                return;
            }
            // FIX: Use 4-arg constructor
            addMessageToChat(sender, new MessageModel(sender, content, time, false));
        }
        else if (type.equals("HISTORY")) {
            try {
                long id = Long.parseLong(parts[1]);
                String hSender = parts[2];
                String hTime = parts[3];
                String hContent = parts[4];

                // Default timestamp to 0 for old history (safest option)//new
                long hRawTime = 0;

                boolean isMe = hSender.equalsIgnoreCase(myUsername);
                String chatKey = "Global";

                if (!hSender.equalsIgnoreCase(myUsername) && !hSender.equalsIgnoreCase("Server")) {
                    chatKey = hSender;
                }

                if (!chatHistory.containsKey(chatKey)) {
                    chatHistory.put(chatKey, FXCollections.observableArrayList());
                }

                // FIX: Use the 6-argument constructor for History
                chatHistory.get(chatKey).add(new MessageModel(id, hSender, hContent, hTime, isMe, hRawTime));

            } catch (Exception e) {
                System.out.println("Error parsing history: " + rawMessage);
            }
        }
        // ... inside handleIncomingMessage ...
        else if (type.equals("HISTORY")) {
            try {
                long id = Long.parseLong(parts[1]);
                String hSender = parts[2];
                String hTime = parts[3];
                String hContent = parts[4];

                // --- CHANGE THIS LINE ---
                // Old: long hRawTime = 0;
                // New: Set to Current Time so they are treated as "Fresh" and deletable
                long hRawTime = System.currentTimeMillis();
                // -----------------------

                boolean isMe = hSender.equalsIgnoreCase(myUsername);
                String chatKey = "Global";

                if (!hSender.equalsIgnoreCase(myUsername) && !hSender.equalsIgnoreCase("Server")) {
                    chatKey = hSender;
                }

                if (!chatHistory.containsKey(chatKey)) {
                    chatHistory.put(chatKey, FXCollections.observableArrayList());
                }

                chatHistory.get(chatKey).add(new MessageModel(id, hSender, hContent, hTime, isMe, hRawTime));

            } catch (Exception e) {
                System.out.println("Error parsing history: " + rawMessage);
            }
        }
        else if (type.equals("REVOKE")) {
            // Updates UI when message is deleted
            long idToRevoke = Long.parseLong(parts[1]);
            for (ObservableList<MessageModel> list : chatHistory.values()) {
                for (MessageModel m : list) {
                    if (m.id == idToRevoke) {
                        m.content = "🚫 This message was deleted";
                        if (messageList.getItems() == list) messageList.refresh();
                        return;
                    }
                }
            }
        }
    }

    private void handleSystemCommand(String command) {
        if (command.startsWith("USER_LIST:")) {
            String[] users = command.substring("USER_LIST:".length()).split(",");
            updateUserList(users);
        } else if (command.startsWith("USER_JOIN:")) {
            String newUser = command.substring("USER_JOIN:".length());
            if (!newUser.equalsIgnoreCase(myUsername)) usersList.getItems().add(1, newUser);
        } else if (command.startsWith("USER_LEFT:")) {
            String leftUser = command.substring("USER_LEFT:".length());
            usersList.getItems().removeIf(u -> u.equalsIgnoreCase(leftUser));
            addSystemMessage(leftUser + " left the chat.");
        } else {
            if (command != null && !command.trim().isEmpty()) {
                addSystemMessage(command);
            }
        }
    }

    // --- UI UPDATES ---
    private void updateUserList(String[] users) {
        String selected = usersList.getSelectionModel().getSelectedItem();
        usersList.getItems().clear();
        usersList.getItems().add("Global");

        if (users != null) {
            for (String u : users) {
                if (!u.trim().isEmpty() && !u.equalsIgnoreCase(myUsername)) {
                    usersList.getItems().add(u.trim());
                }
            }
        }
        // Always add myself at the bottom
        usersList.getItems().add(myUsername + " (You)");

        if (selected != null && usersList.getItems().contains(selected)) {
            usersList.getSelectionModel().select(selected);
        } else {
            usersList.getSelectionModel().select(0);
        }
    }

    private void updateProgress(String fileName, double percent) {
        if (percent <= 0.0 || percent >= 1.0) {
            fileProgressBar.setVisible(false);
            fileProgressBar.setManaged(false);
            progressLabel.setVisible(false);
            progressLabel.setManaged(false);
        } else {
            fileProgressBar.setVisible(true);
            fileProgressBar.setManaged(true);
            progressLabel.setVisible(true);
            progressLabel.setManaged(true);
            progressLabel.setText("Downloading " + fileName + " (" + (int)(percent * 100) + "%)");
            fileProgressBar.setProgress(percent);
        }
    }

    // --- SENDING ACTIONS ---
    @FXML
    private void sendMessage() {
        String text = inputField.getText().trim();
        if (text.isEmpty() || !isLoggedIn) return;
        // --- NEW: AI MODE CHECK ---
        if (isAiMode) {
            try {
                // Protocol: "Vellum AI:Message" -> ClientHandler intercepts this
                client.sendMessage("Vellum AI:" + text);

                String time = LocalTime.now().format(DateTimeFormatter.ofPattern("hh:mm a"));
                aiHistory.add(new MessageModel("You", text, time, true));
                inputField.clear();
                messageList.scrollTo(aiHistory.size() - 1);
            } catch (Exception e) {
                aiHistory.add(new MessageModel("System", "Failed to reach AI.", "", false));
            }
            return; // Stop here, don't run normal logic
        }
        String currentChat = cleanUserName(usersList.getSelectionModel().getSelectedItem());

        // Protocol: "RECIPIENT:MESSAGE"
        String protocolMsg;
        if (currentChat.equals("Global")) {
            protocolMsg = "Global:" + text;
        } else {
            protocolMsg = currentChat + ":" + text;
        }

        try {
            client.sendMessage(protocolMsg);

            String time = LocalTime.now().format(DateTimeFormatter.ofPattern("hh:mm a"));
            // Manually add my own message to the UI
            if (!text.startsWith("/")) {
            addMessageToChat(currentChat, new MessageModel("You", text, time, true));
            }
            inputField.clear();
        } catch (Exception e) {
            addSystemMessage("Failed to send message!");
        }
    }

    @FXML
    private void sendFileAction() {
        FileChooser fileChooser = new FileChooser();
        File selectedFile = fileChooser.showOpenDialog(null);

        if (selectedFile != null) {
            String currentChat = cleanUserName(usersList.getSelectionModel().getSelectedItem());

            // 1. Save Original State
            Node originalGraphic = fileButton.getGraphic();
            String originalText = fileButton.getText();
            String originalStyle = fileButton.getStyle();

            // 2. USE THE CUSTOM SPINNER
            StackPane customSpinner = createCustomSpinner();

            // 3. Apply to Button
            fileButton.setGraphic(customSpinner);
            fileButton.setText("");
            fileButton.setStyle("-fx-background-color: transparent; -fx-border-color: transparent;");
            fileButton.setDisable(true);

            // 4. Start Upload
            new Thread(() -> {
                try {
                    client.sendFile(currentChat, selectedFile);
                    Platform.runLater(() -> addSystemMessage("File sent to " + currentChat));
                } catch (Exception e) {
                    Platform.runLater(() -> addSystemMessage("Error sending file: " + e.getMessage()));
                } finally {
                    Platform.runLater(() -> {
                        // 5. Restore Original State
                        fileButton.setGraphic(originalGraphic);
                        fileButton.setText(originalText);
                        fileButton.setStyle(originalStyle);
                        fileButton.setDisable(false);
                    });
                }
            }).start();
        }
    }

    // --- HELPERS ---
    private String cleanUserName(String raw) {
        if (raw == null) return "Global";
        if (raw.contains(" (You)")) return myUsername;
        return raw.trim();
    }

    private void addMessageToChat(String chatKey, MessageModel msg) {
        if (!chatHistory.containsKey(chatKey)) {
            chatHistory.put(chatKey, FXCollections.observableArrayList());
        }
        chatHistory.get(chatKey).add(msg);

        // Only scroll if we are currently looking at this chat
        String viewing = cleanUserName(usersList.getSelectionModel().getSelectedItem());
        if (chatKey.equalsIgnoreCase(viewing)) {
            messageList.scrollTo(messageList.getItems().size() - 1);
        }
    }

    private void addSystemMessage(String text) {
        // System messages usually go to Global, or the current view
        String viewing = cleanUserName(usersList.getSelectionModel().getSelectedItem());
        // For safety, add to Global history or just display on current
        if (messageList.getItems() != null) {
            messageList.getItems().add(new MessageModel("System", text, "", false));
        }
    }

    private void setupListViews() {
        // LISTENER FOR SWITCHING CHATS
        usersList.getSelectionModel().selectedItemProperty().addListener((obs, oldVal, newVal) -> {
            // Only run this if a valid user is selected (avoids null errors when we clearSelection)
            if (newVal != null) {
                // FORCE AI MODE OFF
                isAiMode = false;

                String key = cleanUserName(newVal);
                if (!chatHistory.containsKey(key)) {
                    chatHistory.put(key, FXCollections.observableArrayList());
                }
                messageList.setItems(chatHistory.get(key));
                messageList.scrollTo(messageList.getItems().size() - 1);
            }
        });

        // CUSTOM CELLS FOR USER LIST
        usersList.setCellFactory(list -> new ListCell<String>() {
            @Override
            protected void updateItem(String user, boolean empty) {
                super.updateItem(user, empty);
                if (empty || user == null) { setText(null); setStyle(""); }
                else {
                    setText(user);
                    String style = "-fx-padding: 10px;";
                    if (user.equals("Global")) style += "-fx-font-weight: bold; -fx-text-fill: white;";
                    else if (user.contains("(You)")) style += "-fx-text-fill: #F1C40F; -fx-font-weight: bold;";
                    else style += "-fx-text-fill: #dcddde;";

                    if (isSelected()) setStyle("-fx-background-color: #5865F2; -fx-text-fill: white;");
                    else setStyle(style + "-fx-background-color: transparent;");
                }
            }
        });

        // CUSTOM CELLS FOR MESSAGES (BUBBLES)
// INSIDE setupListViews() -> REPLACE messageList.setCellFactory(...)

        messageList.setCellFactory(list -> new ListCell<MessageModel>() {
            @Override
            protected void updateItem(MessageModel msg, boolean empty) {
                super.updateItem(msg, empty);

                if (empty || msg == null) {
                    setGraphic(null);
                    setStyle("-fx-background-color: transparent;");
                } else {
                    VBox bubble = new VBox(3);
                    bubble.setMaxWidth(350);
                    Text text = new Text(msg.content);
                    text.setFill(Color.WHITE);
                    TextFlow textFlow = new TextFlow(text);
                    Label timeLbl = new Label(msg.time);
                    timeLbl.setStyle("-fx-font-size: 9px; -fx-text-fill: #b9bbbe;");
                    timeLbl.setAlignment(Pos.BOTTOM_RIGHT);
                    timeLbl.setMaxWidth(Double.MAX_VALUE);

                    // --- 1. VISIBILITY FIX: Make 3-Dots Bright White & Big ---//new
                    MenuButton optionsBtn = new MenuButton("⋮");
                    optionsBtn.setStyle("-fx-background-color: transparent; -fx-text-fill: white; -fx-font-size: 18px; -fx-font-weight: bold; -fx-cursor: hand;");

                    // --- 2. SINGLE DELETE OPTION ---
                    MenuItem deleteItem = new MenuItem("Delete");
                    deleteItem.setStyle("-fx-text-fill: red;"); // Make text red to indicate danger

                    // --- 3. POPUP LOGIC ---
                    deleteItem.setOnAction(e -> {
                        showDeleteDialog(msg);
                    });

                    optionsBtn.getItems().add(deleteItem);

                    // Layout Logic (Same as before)
                    HBox row = new HBox(5);
                    if (msg.isSelf) {
                        row.setAlignment(Pos.CENTER_RIGHT);
                        bubble.setStyle("-fx-background-color: #005c4b; -fx-background-radius: 10px 10px 0px 10px; -fx-padding: 8px;");
                        bubble.getChildren().addAll(textFlow, timeLbl);
                        row.getChildren().addAll(optionsBtn, bubble);
                    } else if (msg.sender.equals("System")) {
                        row.setAlignment(Pos.CENTER);
                        bubble.setStyle("-fx-background-color: transparent; -fx-padding: 2px;");
                        text.setFill(Color.web("#95a5a6"));
                        text.setStyle("-fx-font-size: 11px; -fx-font-style: italic;");
                        bubble.getChildren().add(textFlow);
                        row.getChildren().add(bubble);
                    } else {
                        row.setAlignment(Pos.CENTER_LEFT);
                        bubble.setStyle("-fx-background-color: #202c33; -fx-background-radius: 10px 10px 10px 0px; -fx-padding: 8px;");
                        Label nameLbl = new Label(msg.sender);
                        nameLbl.setStyle("-fx-text-fill: " + getUserColor(msg.sender) + "; -fx-font-weight: bold; -fx-font-size: 10px;");
                        bubble.getChildren().addAll(nameLbl, textFlow, timeLbl);
                        row.getChildren().addAll(bubble, optionsBtn);
                    }
                    setGraphic(row);
                    setStyle("-fx-background-color: transparent;");
                }
            }
        });
    }

    private void setupInputHandlers() {
        inputField.addEventFilter(KeyEvent.KEY_PRESSED, event -> {
            if (event.getCode() == KeyCode.ENTER) { event.consume(); sendMessage(); }
        });
    }
@FXML
    private void handleLeaveAction(){
        if (client!=null && isLoggedIn){
            try
            {client.sendMessage("/bye");
            isLoggedIn = false;
            }
            catch (Exception e){
                System.out.println("Server already disconnected or error sending bye: " + e.getMessage());
            }
        }
        //Platform.exit();
        //System.exit(0);
    }

    @FXML
    private void handleReconnectAction() {
        if (!isLoggedIn) {
            reconnectButton.setDisable(true);
            new Thread(() -> {
                try {
                    Platform.runLater(() -> addSystemMessage("Attempting to reconnect..."));

                    // --- CRITICAL STEP 1: CREATE NEW CLIENT INSTANCE ---
                    // We pass 'null' for listeners initially, we will set them in a moment.
                    Client newClient = new Client(null, null);

                    addSystemMessage("1");

                    // --- CRITICAL STEP 2: SETUP LISTENERS BEFORE CONNECTING ---
                    // We need to define what happens when messages arrive on this NEW client
                    newClient.setMessageListener(msg -> Platform.runLater(() -> handleIncomingMessage(msg)));

                    newClient.setProgressListener((fileName, percent) ->
                            Platform.runLater(() -> updateProgress(fileName, percent))
                    );
                    addSystemMessage("2");
                    // --- STEP 3: CONNECT (This starts the new threads inside Client.java) ---
                    // Note: Your Client.java uses TWO ports (chatPort, filePort).
                    // Based on your previous code, chat is 19239. I am assuming file is 19240.
                    // CHECK YOUR SERVER CONSTANTS FOR THE FILE PORT!
                    int chatPort = 19239;
                    int filePort = 5000; // <--- UPDATE THIS IF DIFFERENT ON SERVER

                    newClient.connect("127.0.0.1", chatPort, filePort);
                    addSystemMessage("3");
                    // --- STEP 4: UPDATE CONTROLLER REFERENCE ---
                    this.client = newClient;

                    // --- STEP 5: RE-AUTHENTICATE ---
                    // The server treats this as a fresh connection, so we must log in again.
                    client.sendMessage("AUTH|LOGIN|" + myUsername + "|" + myPassword);
                    addSystemMessage("3");
                    // --- STEP 6: FORCE UPDATE LIST ---
                    // Wait a moment for login to process, then ask for the user list

                    //client.sendMessage("/list");
                    addSystemMessage("5");
                    Platform.runLater(() -> {
                        isLoggedIn = true;
                        addSystemMessage("Reconnected successfully!");
                        usersList.getItems().clear();

                        usersList.getItems().add("Global");
                        usersList.getItems().add(myUsername + " (You)");
                        try {
                            addSystemMessage("6");
                            Thread.sleep(500);
                            client.sendMessage("/list");
                        } catch (IOException e) {
                            throw new RuntimeException(e);
                        } catch (InterruptedException e) {
                            throw new RuntimeException(e);
                        }
                        reconnectButton.setDisable(false); // Re-enable if you disabled it
                    });

                } catch (Exception e) {
                    Platform.runLater(() -> addSystemMessage("Reconnect failed: " + e.getMessage()));
                    e.printStackTrace();
                }
            }).start();
        }
    }

    @FXML
    private void toggleAIMode() {
        if (isAiMode) {
            // TOGGLE OFF: Go back to Global
            isAiMode = false;
            usersList.getSelectionModel().select("Global");
            // The listener on usersList will handle switching the view back to Global chat
        } else {
            // TOGGLE ON: Switch to AI
            isAiMode = true;

            // 1. Visually deselect real users
            usersList.getSelectionModel().clearSelection();

            // 2. Switch the view to AI History
            messageList.setItems(aiHistory);
            messageList.scrollTo(aiHistory.size() - 1);

            // 3. Clear input focus
            inputField.requestFocus();

            // Optional: Add a system note if empty
            if (aiHistory.isEmpty()) {
                aiHistory.add(new MessageModel("System", "Vellum AI Connected. Ask away!", "", false));
            }
        }
    }

    private String getUserColor(String username) {
        // 1. A palette of bright/neon colors suitable for dark themes
        String[] colors = {
                "#E74C3C", // Red
                "#E67E22", // Orange
                "#F1C40F", // Yellow
                "#2ECC71", // Emerald Green
                "#1ABC9C", // Teal
                "#3498DB", // Blue
                "#9B59B6", // Purple
                "#FF7979", // Pink
                "#BADC58"  // Lime
        };

        // 2. Use the username's hash code to pick an index
        // Math.abs ensures we don't get negative numbers
        int index = Math.abs(username.hashCode()) % colors.length;

        return colors[index];
    }


    // INTERNAL MODEL
    private static class MessageModel {
        long id; // <--- NEW: Stores the Database ID
        String sender;
        String content;
        String time;
        boolean isSelf;
        long rawTimestamp;
        // Constructor for HISTORY (with ID and Timestamp)
        public MessageModel(long id, String s, String c, String t, boolean i, long rawTimestamp) {
            this.id = id; sender=s; content=c; time=t; isSelf=i; this.rawTimestamp = rawTimestamp;
        }

        // Constructor for Live Messages (ID = -1, Timestamp = Now)
        public MessageModel(String s, String c, String t, boolean i) {
            this.id = -1; sender=s; content=c; time=t; isSelf=i; this.rawTimestamp = System.currentTimeMillis();
        }
    }


    // Helper to create a custom NEON spinner
    private StackPane createCustomSpinner() {
        // 1. Create a partial circle (Arc)
        Arc arc = new Arc();
        arc.setRadiusX(15); // Width
        arc.setRadiusY(15); // Height
        arc.setStartAngle(0);
        arc.setLength(270); // 270 degrees (leaves a gap so you see it spinning)
        arc.setType(ArcType.OPEN);
        arc.setFill(null); // No inside color

        // 2. Make it BRIGHT NEON
        arc.setStroke(Color.web("#ffffff")); // Neon Green (Change to #00FFFF for Cyan)
        arc.setStrokeWidth(4); // Thicker line for better visibility

        // 3. Add a Glow Effect (Key for brightness)
        DropShadow glow = new DropShadow();
        glow.setColor(Color.web("#ffffff")); // Same neon color
        glow.setRadius(20);
        glow.setSpread(0.6); // Makes the glow intense
        arc.setEffect(glow);

        // 4. Create the Animation
        RotateTransition rotate = new RotateTransition(Duration.seconds(1), arc);
        rotate.setByAngle(360);
        rotate.setCycleCount(Animation.INDEFINITE);
        rotate.setInterpolator(javafx.animation.Interpolator.LINEAR);
        rotate.play();

        // 5. Wrap in a Pane and return
        return new StackPane(arc);
    }
    //new
    @FXML
    private void handleClearChatAction() {
        if (!isLoggedIn) return;

        // 1. Get the current person we are talking to
        String currentChat = cleanUserName(usersList.getSelectionModel().getSelectedItem());

        // Safety Check: Don't clear "Global" unless you really mean to (optional)
        if (currentChat.equals("Global")) {
            // Optional: Show alert saying "You cannot clear Global chat" or allow it.
            // For now, let's allow it but only for your view.
        }

        // 2. Clear Local UI (Instant Feedback)
        if (chatHistory.containsKey(currentChat)) {
            chatHistory.get(currentChat).clear(); // Wipes the list in memory
        }
        messageList.getItems().clear(); // Wipes the visual list

        // Optional: Add a system note
        addSystemMessage("You cleared this chat.");

        // 3. Send Command to Server
        // Format: /clearChat USERNAME
        try {
            if (isAiMode) {
                client.sendMessage("/clearChat Vellum AI");
                // Clear AI history in memory too
                aiHistory.clear();
            } else {
                client.sendMessage("/clearChat " + currentChat);
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    private void showDeleteDialog(MessageModel msg) {
        Alert alert = new Alert(Alert.AlertType.CONFIRMATION);
        alert.setTitle("Delete Message");
        alert.setHeaderText("How do you want to delete this message?");
        alert.setContentText("This action cannot be undone.");

        ButtonType btnMe = new ButtonType("Delete for Me");
        ButtonType btnCancel = new ButtonType("Cancel", ButtonBar.ButtonData.CANCEL_CLOSE);

        alert.getButtonTypes().setAll(btnMe, btnCancel);

        // --- LOGIC FIX START ---

        // We calculate time difference
        long diff = System.currentTimeMillis() - msg.rawTimestamp;
        long twoDaysInMillis = 48L * 60L * 60L * 1000L;

        // SHOW BUTTON IF:
        // 1. I sent it (isSelf)
        // 2. AND ( It has a valid ID  OR  It is a History Message )
        // Note: We removed the 'diff' check so you can see the button on old messages too.
        if (msg.isSelf && msg.id != -1) {
            ButtonType btnEveryone = new ButtonType("Delete for Everyone");
            alert.getButtonTypes().add(1, btnEveryone);
        }
        // --- LOGIC FIX END ---

        alert.showAndWait().ifPresent(type -> {
            if (type.getText().equals("Delete for Me")) {
                messageList.getItems().remove(msg);
                if (msg.id != -1) {
                    try { client.sendMessage("/deleteMe " + msg.id); }
                    catch (Exception e) { e.printStackTrace(); }
                }
            }
            else if (type.getText().equals("Delete for Everyone")) {
                try {
                    client.sendMessage("/deleteAll " + msg.id);
                    // Optional: Optimistically update UI
                    msg.content = "🚫 This message was deleted";
                    messageList.refresh();
                }
                catch (Exception e) { e.printStackTrace(); }
            }
        });
    }
}
