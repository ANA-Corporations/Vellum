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
import javafx.scene.layout.*;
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
import javafx.util.Duration;
import javafx.scene.control.MenuButton;
import javafx.scene.control.MenuItem;
import javafx.scene.control.ContextMenu;
import javafx.geometry.Insets;
import javafx.scene.layout.StackPane;
import javafx.scene.effect.DropShadow;

/**
 * Controller class for the main Chat Interface of the Vellum Application.
 * This class manages the UI lifecycle, handles network events (sending/receiving messages),
 * manages chat history (Global, Private, AI), and handles file transfers.
 * It interacts directly with the {@link Client} class for network operations.
 */

public class ChatController {

    @FXML private ListView<MessageModel> messageList;
    @FXML private TextField inputField;
    @FXML private ListView<String> usersList;
    @FXML private Button sendButton;
    @FXML private Button fileButton;
    @FXML private HBox chatBarWrapper;
    @FXML Button leaveButton ;
    @FXML private SplitPane mainSplitPane;//variable for split pane
    @FXML private Label chatLabel;//variable for chatLabel
    @FXML private AnchorPane sideBar; //variable for left anchor pane
    @FXML private AnchorPane chatArea;//variable for right anchor pane

    // Stores the list of messages for every user you talk to
    private Map<String, ObservableList<MessageModel>> chatHistory = new HashMap<>();
    private ObservableList<MessageModel> aiHistory = FXCollections.observableArrayList();
    private static final int CHAT_PORT = 3939;
    private static final int FILE_PORT = 2323;
    private Client client;
    private String myUsername;
    private String myPassword;
    private Node originalFileButtonGraphic;
    private Label downloadPercentageLabel;
    private boolean isLoggedIn = false;
    private boolean isAiMode = false;
    private boolean isGlobalMode = true; // By default hum Global mein honge


    /**
     * Initializes the controller class.
     * This method is automatically called after the fxml file has been loaded.
     * It sets up the initial UI state, listeners, and data structures.
     */

    @FXML
    public void initialize() {

        // 1. SETUP UI (Progress Bar - Hidden by default)

        //Download Percentage Label Setup (Hidden by default)
        downloadPercentageLabel = new Label("0%");
        downloadPercentageLabel.setStyle("-fx-font-size: 13px; -fx-text-fill: #2ECC71; -fx-font-weight: bold;");
        downloadPercentageLabel.setVisible(false);

        // 2. INIT CHAT MAPS
        chatHistory.put("Global", FXCollections.observableArrayList());
        usersList.getSelectionModel().select(0);
        messageList.setItems(chatHistory.get("Global"));

        setupListViews();
        setupUserListRendering();
        setupInputHandlers();

        // App start hote hi Global Icon laga do
        Platform.runLater(() -> {
            switchToGlobal();
        });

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

        Platform.runLater(() -> {
            switchToGlobal();

            //  Yeh line sirf isliye zaroori hai agar aapka fileButton FXML mein graphic rakhta hai.
            if (fileButton != null && originalFileButtonGraphic == null) {
                originalFileButtonGraphic = fileButton.getGraphic();
            }
        });
    }

    /**
     * Configures the controller with the authenticated client and user details.
     * This is typically called from the LoginController upon successful authentication.
     *
     * @param activeClient The active network client connected to the server.
     * @param username     The username of the current user.
     * @param password     The password of the current user (stored for reconnection).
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

        // 1. Define the logic to run when X is clicked
        javafx.event.EventHandler<javafx.stage.WindowEvent> closeHandler = event -> {
            if (client != null && isLoggedIn) {
                try { client.sendMessage("/bye"); } catch (Exception e) {}
            }
            Platform.exit();
            System.exit(0);
        };

        // 2. Define how to attach it to the stage
        Runnable attachHandler = () -> {
            if (chatBarWrapper.getScene() != null && chatBarWrapper.getScene().getWindow() != null) {
                javafx.stage.Stage stage = (javafx.stage.Stage) chatBarWrapper.getScene().getWindow();
                stage.setOnCloseRequest(closeHandler);
            }
        };

        // 3. LOGIC TREE: Handle every possible state of the Window
        if (chatBarWrapper.getScene() == null) {

            chatBarWrapper.sceneProperty().addListener((obs, oldScene, newScene) -> {
                if (newScene != null) {
                    if (newScene.getWindow() != null) {
                        attachHandler.run();
                    } else {
                        newScene.windowProperty().addListener((obs2, oldWindow, newWindow) -> {
                            if (newWindow != null) attachHandler.run();
                        });
                    }
                }
            });
        }
        else if (chatBarWrapper.getScene().getWindow() == null) {
            // Case B: Scene exists, but No Window? Wait for Window.
            chatBarWrapper.getScene().windowProperty().addListener((obs, oldWindow, newWindow) -> {
                if (newWindow != null) attachHandler.run();
            });
        }
        else {
            // Case C: Everything is ready? Attach immediately.
            attachHandler.run();
        }

    }

    /**
     * Processes incoming raw messages from the server.
     * Parses the protocol (e.g., GLOBAL, PRIVATE, HISTORY, REVOKE) and updates
     * the appropriate data models and UI components.
     *
     * @param rawMessage The pipe-delimited string received from the server.
     */
    private void handleIncomingMessage(String rawMessage) {
        // 1. Split by 7 to handle all fields (ID, Recipient, etc.)
        String[] parts = rawMessage.split("\\|", 7);

        if (parts.length < 2) return;
        String type = parts[0];

        // --- SYSTEM & COMMANDS ---
        if (type.equals("SYSTEM")) {
            if (parts.length >= 4) handleSystemCommand(parts[3]);
        }

        // --- LIVE MESSAGES ---
        // Inside ChatController.java -> handleIncomingMessage()

        // ... existing code ...
        else if (type.equals("GLOBAL")) {
            // NEW FORMAT: GLOBAL | ID | Sender | Time | Content
            long msgId = Long.parseLong(parts[1]);
            String sender = parts[2];
            String time = parts[3];
            String content = parts[4];

            addMessageToChat("Global", new MessageModel(msgId, sender, content, time, false, System.currentTimeMillis()));
        }
        else if (type.equals("PRIVATE")) {
            // NEW FORMAT: PRIVATE | ID | Sender | Time | Content
            long msgId = Long.parseLong(parts[1]);
            String sender = parts[2];
            String time = parts[3];
            String content = parts[4];

            if (sender.equals("Vellum AI")) {
                // AI logic remains same (or you can update if needed, but usually AI follows different path)
                aiHistory.add(new MessageModel("Vellum AI", content, time, false));
                if (isAiMode) messageList.scrollTo(aiHistory.size() - 1);
                return;
            }

            // Pass the msgId to the model
            addMessageToChat(sender, new MessageModel(msgId, sender, content, time, false, System.currentTimeMillis()));
        }

        // --- HISTORY LOADING ---
        else if (type.equals("HISTORY")) {
            try {
                long id = Long.parseLong(parts[1]);
                String hSender = parts[2];
                String hRecipient = parts[3];
                String hTime = parts[4];
                String hContent = parts[5];
                long hRawTime = System.currentTimeMillis(); // Set to NOW so delete works

                boolean isMe = hSender.equalsIgnoreCase(myUsername);
                String chatKey = "Global";

                // Tab Logic
                if (hRecipient.equalsIgnoreCase("Global")) chatKey = "Global";
                else if (isMe) chatKey = hRecipient;
                else chatKey = hSender;

                if (!chatHistory.containsKey(chatKey)) {
                    chatHistory.put(chatKey, FXCollections.observableArrayList());
                }

                // Duplicate Check
                boolean exists = false;
                for (MessageModel m : chatHistory.get(chatKey)) {
                    if (m.id == id) { exists = true; break; }
                }
                if (!exists) {
                    chatHistory.get(chatKey).add(new MessageModel(id, hSender, hContent, hTime, isMe, hRawTime));
                    if (chatKey.equals(getCurrentChatName())){
                        scrollToBottom();
                    }
                }

                // Add user to sidebar if missing
                if (!chatKey.equals("Global")) {
                    String finalKey = chatKey;
                    if (usersList.getItems().stream().noneMatch(u -> u.equalsIgnoreCase(finalKey))) {
                        usersList.getItems().add(finalKey);
                    }
                }

            } catch (Exception e) {
                System.out.println("Error parsing history: " + rawMessage);
            }
        }

        // --- AI HISTORY (THE NEW PART) ---
        // Inside handleIncomingMessage...

        else if (type.equals("AI_HISTORY")) {
            try {
                // Format: AI_HISTORY | ID | Sender | Time | Content
                long id = Long.parseLong(parts[1]);
                String hSender = parts[2];
                String hTime = parts[3];
                String hContent = parts[4];

                boolean isMe = hSender.equalsIgnoreCase(myUsername);

                // ---: DUPLICATE CHECK START ---
                boolean exists = false;
                for (MessageModel m : aiHistory) {
                    // Check if this ID already exists in the list
                    if (m.id == id) {
                        exists = true;
                        break;
                    }
                }

                // Only add if it is NEW
                if (!exists) {
                    aiHistory.add(new MessageModel(id, hSender, hContent, hTime, isMe, System.currentTimeMillis()));
                }
                // --- FIX END ---

            } catch (Exception e) {
                System.out.println("Error parsing AI history");
            }
        }
        // --- SYNC (ID UPDATE) ---
        // ... inside handleIncomingMessage ...

        else if (type.equals("MSG_SYNC")) {
            // Format: MSG_SYNC | RealID | ServerTime
            long realId = Long.parseLong(parts[1]);
            String serverTime = parts[2]; // <--- NEW

            String currentChat = cleanUserName(usersList.getSelectionModel().getSelectedItem());

            // Helper to update the list
            ObservableList<MessageModel> targetList = null;
            if (isAiMode) targetList = aiHistory;
            else if (chatHistory.containsKey(currentChat)) targetList = chatHistory.get(currentChat);

            if (targetList != null) {
                // Search backwards for the unsynced message
                for (int i = targetList.size() - 1; i >= 0; i--) {
                    MessageModel m = targetList.get(i);
                    if (m.isSelf && m.id == -1) {
                        m.id = realId;        // Sync ID
                        m.time = serverTime;  // Sync Time

                        // FORCE UI REFRESH (So the time updates visually)
                        messageList.refresh();

                        //System.out.println("DEBUG: Synced ID " + realId + " Time " + serverTime);
                        break;
                    }
                }
            }
        }

        // --- DELETION ---
        else if (type.equals("REVOKE")) {
            long idToRevoke = Long.parseLong(parts[1]);
            Platform.runLater(() -> {
                // Check Human Chats
                for (ObservableList<MessageModel> list : chatHistory.values()) {
                    for (MessageModel m : list) {
                        if (m.id == idToRevoke) {
                            m.content = "🚫 This message was deleted";
                            if (messageList.getItems() == list) messageList.refresh();
                            return;
                        }
                    }
                }
                // Check AI Chat
                for (MessageModel m : aiHistory) {
                    if (m.id == idToRevoke) {
                        m.content = "🚫 This message was deleted";
                        if (isAiMode) messageList.refresh();
                        return;
                    }
                }
            });
        }
    }

    /**
     * Handles system-level commands received from the server (e.g., USER_LIST, USER_JOIN).
     *
     * @param command The system command string.
     */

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

    /**
     * Updates the user list displayed in the sidebar.
     * Ensures "Global" is not added as a user and "You" is appended at the bottom.
     *
     * @param users Array of usernames received from the server.
     */
    private void updateUserList(String[] users) {
        String selected = usersList.getSelectionModel().getSelectedItem();
        usersList.getItems().clear();

        if (users != null) {
            for (String u : users) {
                if (!u.trim().isEmpty() && !u.equalsIgnoreCase(myUsername) && !u.equalsIgnoreCase("Global")&&!(u.equalsIgnoreCase("Server"))) {
                    usersList.getItems().add(u.trim());
                }
            }
        }
        // Always add myself at the bottom
        usersList.getItems().add(myUsername + " (You)");

        if (!isGlobalMode && selected != null && usersList.getItems().contains(selected)) {
            usersList.getSelectionModel().select(selected);
        } else {
            usersList.getSelectionModel().clearSelection();
        }
    }

    /**
     * Updates the UI to reflect file download/upload progress.
     * Manages the spinner animation on the file button.
     *
     * @param fileName The name of the file being transferred.
     * @param percent  The completion percentage (0.0 to 1.0).
     */

    private void updateProgress(String fileName, double percent) {
        if (percent <= 0.0 || percent >= 1.0) {
            // --- 1. DOWNLOAD COMPLETE HONE PAR ---

            // Agar fileButton abhi bhi custom spinner dikha raha hai to usay original graphic se restore kar den.
            // Kyunki hum nahi jante original graphic kya tha, hum simply button ko 'default' kar denge
            // Taake agli file transfer shuru ho sake
            if (originalFileButtonGraphic != null) {
                fileButton.setGraphic(originalFileButtonGraphic);
            } else {
                fileButton.setGraphic(null);
            }

            fileButton.setText("");
            fileButton.setDisable(false);
            fileButton.setStyle(null); // Clear any custom style
            fileButton.getStyleClass().setAll("button","file-btn"); // Restore original style class

            // Percentage label chupao
            downloadPercentageLabel.setVisible(false);
        } else {
            // --- 2. DOWNLOAD START HAI ---

            // Check karein kya button already spinner mein convert ho chuka hai?
            if (fileButton.getGraphic() == null || fileButton.getGraphic() != downloadPercentageLabel.getParent()) {

                // Agar nahi hua, to use custom spinner mein badal do
                StackPane customSpinner = createCustomSpinner(); // Spinner Banao
                customSpinner.getChildren().add(downloadPercentageLabel); // Percentage label add karo
                StackPane.setAlignment(downloadPercentageLabel, Pos.CENTER);
                fileButton.setGraphic(customSpinner);
                fileButton.setText("");
                fileButton.setDisable(true);
                fileButton.setStyle("-fx-background-color: transparent;-fx-border-color: transparent;");
                fileButton.getStyleClass().setAll();
            }
            // Percentage label update karo
            int percentage = (int)(percent * 100);
            downloadPercentageLabel.setText(percentage + "%");
            downloadPercentageLabel.setVisible(true);
        }
    }

    /**
     * Sends the text currently in the input field to the selected recipient (Global, Private, or AI).
     * Constructs the appropriate protocol message and sends it via the client.
     */
    @FXML
    private void sendMessage() {
        String text = inputField.getText().trim();
        if (text.isEmpty() || !isLoggedIn) return;
        // ---  AI MODE CHECK ---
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
            return;
        }
        String currentChat ;

        // Protocol: "RECIPIENT:MESSAGE"
        String protocolMsg;
        if (isGlobalMode) {
            currentChat = "Global";
        } else {
            currentChat = cleanUserName(usersList.getSelectionModel().getSelectedItem());
        }

        // Safety check: Agar private mode mein hain lekin koi select nahi kia
        if (currentChat == null) {
            addSystemMessage("Please select a User");
            return;
        }// Protocol Logic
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

    /**
     * Opens a file chooser dialog and initiates a file transfer to the selected user.
     * executed on a separate thread to avoid freezing the UI.
     */

    @FXML
    private void sendFileAction() {
        FileChooser fileChooser = new FileChooser();
        File selectedFile = fileChooser.showOpenDialog(null);

        if (selectedFile != null) {
            String currentChat = cleanUserName(usersList.getSelectionModel().getSelectedItem());
            new Thread(() -> {
                try {
                    client.sendFile(currentChat, selectedFile);
                    Platform.runLater(() -> addSystemMessage("File sent to " + currentChat));
                } catch (Exception e) {
                    Platform.runLater(() -> addSystemMessage("Error sending file: " + e.getMessage()));
                }
            }).start();
        }
    }

    /**
     * Utilities method to clean up the username string.
     * Removes "(You)" and trims whitespace.
     *
     * @param raw The raw username string from the UI.
     * @return The clean username.
     */
    private String cleanUserName(String raw) {
        if (raw == null) return "Global";
        if (raw.contains(" (You)")) return myUsername;
        return raw.trim();
    }

    /**
     * Adds a message model to the appropriate chat history list and scrolls the view if necessary.
     *
     * @param chatKey The key identifying the chat (e.g., "Global" or a username).
     * @param msg     The MessageModel object to add.
     */

    private void addMessageToChat(String chatKey, MessageModel msg) {
        if (!chatHistory.containsKey(chatKey)) {
            chatHistory.put(chatKey, FXCollections.observableArrayList());
        }
        chatHistory.get(chatKey).add(msg);
        // 1. Check karein ke kya hum wahi chat dekh rahe hain?
        String viewing = getCurrentChatName(); // Ye helper method use karein
        // Only scroll if we are currently looking at this chat

        if (chatKey.equalsIgnoreCase(viewing)) {
            // 2. Scrolling hamesha Platform.runLater mein karein
            // taake list mein item add hone aur render hone ka waqt mil jaye.
            Platform.runLater(() -> {
                // messageList.getItems().size() - 1 = last index
                messageList.scrollTo(messageList.getItems().size() - 1);
            });
        }
    }

    /**
     * Adds a local system message to the current chat view.
     *
     * @param text The system message text.
     */

    private void addSystemMessage(String text) {
        // System messages usually go to Global, or the current view
        String viewing = cleanUserName(usersList.getSelectionModel().getSelectedItem());
        // For safety, add to Global history or just display on current
        if (messageList.getItems() != null) {
            messageList.getItems().add(new MessageModel("System", text, "", false));
        }
    }

    /**
     * Configures the ListViews with custom CellFactories.
     * Handles the rendering of message bubbles, user avatars, and context menus.
     */

    private void setupListViews() {
        // 1. Switching Chats Listener
        usersList.getSelectionModel().selectedItemProperty().addListener((obs, oldVal, newVal) -> {
            if (newVal != null) {
                isAiMode = false;
                isGlobalMode = false;

                chatLabel.setText(newVal.replace(" (You)", ""));

                updateHeaderIcon(cleanUserName(newVal));

                String key = cleanUserName(newVal);
                if (!chatHistory.containsKey(key)) chatHistory.put(key, FXCollections.observableArrayList());
                messageList.setItems(chatHistory.get(key));
                messageList.scrollTo(messageList.getItems().size() - 1);
            }
        });

        messageList.setCellFactory(list -> new ListCell<MessageModel>() {
            @Override
            protected void updateItem(MessageModel msg, boolean empty) {
                super.updateItem(msg, empty);

                if (empty || msg == null) {
                    setGraphic(null);
                    setStyle("-fx-background-color: transparent;");
                } else {
                    // --- 1. SETUP CONTENT (Text, Time, Name) ---
                    VBox contentBox = new VBox(3);
                    contentBox.setMaxWidth(350);

                    Text text = new Text(msg.content);
                    text.setFill(Color.rgb(219,219,219));
                    text.setStyle("-fx-font-size: 15px; -fx-font-family:'Sans Serif';");
                    text.setWrappingWidth(330);
                    TextFlow textFlow = new TextFlow(text);

                    // REQUIREMENT 6: Text indentation (Name se thora agay)
                    VBox.setMargin(textFlow, new Insets(0, 0, 0, 12));

                    Label timeLbl = new Label(msg.time);
                    timeLbl.setStyle("-fx-font-size: 10px; -fx-text-fill: #b9bbbe;");
                    timeLbl.setAlignment(Pos.BOTTOM_RIGHT);
                    timeLbl.setMaxWidth(Double.MAX_VALUE);

                    // --- 2. SETUP BORDER LAYER (Backside) ---
                    Region borderLayer = new Region();

                    // REQUIREMENT 1: User Color
                    String userColor;
                    if (msg.isSelf) {
                        userColor = "#DBDBDB";
                    } else {
                        userColor = getUserColor(msg.sender);
                    }

                    // REQUIREMENT 5: Gradient Fade Logic
                    String gradientStyle;
                    if (msg.isSelf) {
                        // Right side solid -> Left side transparent
                        gradientStyle = "linear-gradient(to left, " + userColor + " 30%, transparent 100%)";
                    } else {
                        // Left side solid -> Right side transparent
                        gradientStyle = "linear-gradient(to right, " + userColor + " 30%, transparent 100%)";
                    }

                    // REQUIREMENT 4: Border width 1.5px (Thinner)
                    borderLayer.setStyle(
                            "-fx-border-color: " + gradientStyle + " transparent " + gradientStyle + " transparent;" +
                                    "-fx-border-width: 1.5px 0px 1.5px 0px;" +
                                    "-fx-background-color: transparent;"
                    );

                    // REQUIREMENT 3: Glow sirf border par
                    DropShadow glow = new DropShadow();
                    glow.setColor(Color.web(userColor));
                    glow.setRadius(10);
                    glow.setSpread(0.4);
                    borderLayer.setEffect(glow);

                    // --- 3. ASSEMBLE LAYERS (StackPane Trick) ---
                    StackPane stack = new StackPane();
                    // Border peechay, Content agay
                    stack.getChildren().addAll(borderLayer, contentBox);

                    // Menu Button
                    MenuButton optionsBtn = new MenuButton("⋮");
                    optionsBtn.setStyle("-fx-background-color: transparent; -fx-text-fill: white; -fx-font-size: 18px; -fx-cursor: hand;");
                    optionsBtn.getStyleClass().add("msg-menu");

                    MenuItem copyItem = new MenuItem("Copy");
                    copyItem.setOnAction(e -> {
                        javafx.scene.input.ClipboardContent content = new javafx.scene.input.ClipboardContent();
                        content.putString(msg.content);
                        javafx.scene.input.Clipboard.getSystemClipboard().setContent(content);
                    });
                    MenuItem deleteItem = new MenuItem("Delete");
                    deleteItem.setStyle("-fx-text-fill: red;");
                    deleteItem.setOnAction(e -> showDeleteDialog(msg));
                    optionsBtn.getItems().addAll(copyItem, deleteItem);

                    // --- 4. FINAL ALIGNMENT ---
                    HBox row = new HBox(10);
                    // REQUIREMENT 2: Extra Spacing (+5 padding)
                    row.setPadding(new Insets(5, 100, 5, 100));

                    if (msg.isSelf) {
                        row.setAlignment(Pos.CENTER_RIGHT);
                        // Padding inside bubble
                        contentBox.setPadding(new Insets(12, 20, 12, 20));
                        contentBox.getChildren().addAll(textFlow, timeLbl);
                        row.getChildren().addAll(optionsBtn, stack);

                    } else if (msg.sender.equals("System")) {
                        row.setAlignment(Pos.CENTER);
                        borderLayer.setVisible(false); // No border for system
                        text.setFill(Color.web("#DBDBDB"));
                        text.setStyle("-fx-font-size: 13px; -fx-font-style: italic;-fx-font-family:Monospaced;");
                        contentBox.getChildren().add(textFlow);
                        row.getChildren().add(contentBox);

                    } else {
                        // --- RECEIVED MESSAGES (OTHERS) ---
                        row.setAlignment(Pos.CENTER_LEFT);

                        // 1. Name Label Banao
                        Label nameLbl = new Label(msg.sender);
                        nameLbl.setStyle("-fx-text-fill: " + userColor + "; -fx-font-weight: bold; -fx-font-size: 12px;");

                        // Thora sa left margin taake naam bubble ki line me aye, bilkul kinare na ho
                        VBox.setMargin(nameLbl, new Insets(0, 0, 2, 5));

                        // 2. Content Box setup (Ab ismay Name add NAHI karna)
                        VBox.setMargin(textFlow, new Insets(3, 0, 0, 28));
                        contentBox.setPadding(new Insets(12, 25, 10, 10));

                        // Sirf Text aur Time bubble ke andar rahenge
                        contentBox.getChildren().addAll(textFlow, timeLbl);

                        // 3. Grouping (Name Uper, Bubble Neechay)
                        VBox messageGroup = new VBox(0); // Vertical box
                        messageGroup.getChildren().addAll(nameLbl, stack); // Pehle naam, phir bubble

                        // 4. Final Row Update
                        row.getChildren().addAll(messageGroup, optionsBtn);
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

    /**
     * Toggles the connection state of the application.
     * If connected, it initiates a disconnect logic.
     * If disconnected, it triggers a network discovery scan to find the server.
     */

    @FXML
    private void handleConnectionToggle() {
        if (isLoggedIn) {
            // --- LOGIC: DISCONNECT ---
            try {
                if (client != null) client.sendMessage("/bye");
            } catch (Exception e) {
                System.out.println("Error disconnecting: " + e.getMessage());
            }
            isLoggedIn = false;

            // UI Change -> GREEN
            updateButtonState(false);

        } else {
            // 1. Reset UI State
            chatHistory.clear();
            aiHistory.clear();
            chatHistory.put("Global", FXCollections.observableArrayList());
            usersList.getItems().clear();
            usersList.getItems().add(myUsername + " (You)");
            switchToGlobal();
            // 2. Start Scanning UI Feedback
            addSystemMessage("Scanning for Vellum Server...");
            updateButtonState(false); // Button ko 'Reconnect' par rakho
            // 3. Use NetworkDiscoveryManager (Runs in its own background thread)
            NetworkDiscoveryManager.findServer(new NetworkDiscoveryManager.DiscoveryListener() {

                // Jab server mil jaye
                @Override
                public void onServerFound(String ipAddress) {
                    // Ye code Network Discovery Thread par chalta hai
                    try {
                        // Naya Client banao
                        Client newClient = new Client(
                                msg -> Platform.runLater(() -> handleIncomingMessage(msg)),
                                (f, p) -> Platform.runLater(() -> updateProgress(f, p))
                        );

                        // Connect using the found IP
                        newClient.connect(ipAddress, CHAT_PORT, FILE_PORT);
                        client = newClient; // Global client ko update karo

                        // Auth
                        client.sendMessage("AUTH|LOGIN|" + myUsername + "|" + myPassword);

                        // 4. UI Update (SUCCESS) - Wapis Platform Thread par
                        Platform.runLater(() -> {
                            isLoggedIn = true;
                            updateButtonState(true); // Button ko 'Disconnect' karo
                            addSystemMessage("Connected to server (" + ipAddress + ")!");

                            // List update
                            try {
                                client.sendMessage("/list");
                            } catch (Exception ex) { }
                            // SCROLL FIX FOR RECONNECT:
                            // Doosra Platform.runLater() use karein taake messages add hone ka waqt mil jaye
                            Platform.runLater(() -> {
                                int lastIndex = messageList.getItems().size() - 1;
                                if (lastIndex >= 0) {
                                    messageList.scrollTo(lastIndex);
                                }
                            });
                        });

                    } catch (IOException e) {
                        // Connection failed after finding IP
                        Platform.runLater(() -> addSystemMessage("Connection failed to " + ipAddress + "."));
                    }
                }

                // Jab scan fail ho jaye (e.g., timeout)
                @Override
                public void onScanFailed(String reason) {
                    // Scan failed (e.g., timed out)
                    Platform.runLater(() -> addSystemMessage("Reconnect failed: " + reason));
                }
            });
        }
    }

    /**
     * Updates the visual state of the Connect/Disconnect button.
     *
     * @param connected True if currently connected, false otherwise.
     */
    private void updateButtonState(boolean connected) {
        leaveButton.getStyleClass().clear(); // Purani classes saaf karo

        if (connected) {
            // RED STYLE
            leaveButton.setText("Disconnect");
            leaveButton.getStyleClass().add("disconnect-btn");
        } else {
            // GREEN STYLE
            leaveButton.setText("Reconnect");
            leaveButton.getStyleClass().add("connect-btn");
        }
    }

    /**
     * Switches the UI and logic to AI Chat Mode.
     * Updates the sidebar visualization and loads AI history.
     */

    @FXML
    private void switchToAI() {

            isAiMode = true;
            isGlobalMode = false;
            chatLabel.setText("Vellum AI");

            // 1. Visually deselect real users
            usersList.getSelectionModel().clearSelection();

            updateHeaderIcon("Vellum AI");

            if (mainSplitPane != null) {
                Platform.runLater(() -> {
                    if (mainSplitPane.getItems().contains(sideBar)) {
                        mainSplitPane.getItems().remove(sideBar);
                        // Right side ko Gol (Round) kar do
                        chatArea.setStyle("-fx-background-radius: 25 0 0 0;");
                        chatBarWrapper.setStyle("-fx-background-radius: 25 0 0 0; -fx-background-color: #525252;");


                    }
                });
            }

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


    /**
     * Switches the UI and logic to Global Chat Mode.
     * Hides the sidebar and loads global history.
     */
    @FXML
    private void switchToGlobal() {
        // 1. AI Mode off
        isAiMode = false;
        isGlobalMode = true;
        // 2. Global Chat select karo
       // usersList.getSelectionModel().select("Global");
        usersList.getSelectionModel().clearSelection();
        chatLabel.setText("Global Chat");

        updateHeaderIcon("Global");

        if (!chatHistory.containsKey("Global")) {
            chatHistory.put("Global", FXCollections.observableArrayList());
        }
        messageList.setItems(chatHistory.get("Global"));
        messageList.scrollTo(messageList.getItems().size() - 1);

        // 3. Side Panel Ghaib (Divider 0 par)
        if (mainSplitPane != null) {
            if (mainSplitPane.getItems().contains(sideBar)) {
                mainSplitPane.getItems().remove(sideBar);
                chatArea.setStyle("-fx-background-radius: 25 0 0 0;");
                chatBarWrapper.setStyle("-fx-background-radius: 25 0 0 0; -fx-background-color: #525252;");

            }
        }
        scrollToBottom();

    }

    /**
     * Switches the UI to Private Chat selection mode.
     * Reveals the sidebar so the user can select a recipient.
     */
    @FXML
    private void switchToPrivate() {
        // 1. AI Mode off karo
        isAiMode = false;
        isGlobalMode = false;
        // 2. Side Panel ko WAPIS dikhao (35% width par)
        // 0.0 = Hidden, 0.35 = Visible (Standard size)
        if (mainSplitPane != null) {
            if (!mainSplitPane.getItems().contains(sideBar)) {
                mainSplitPane.getItems().add(0, sideBar);
                // Wapis Chowkor (Square) kar do
                chatArea.setStyle("-fx-background-radius: 0;");
                chatBarWrapper.setStyle("-fx-background-radius: 0; -fx-background-color: #525252;");
                mainSplitPane.setDividerPositions(0.35);
            }
        }
        usersList.getSelectionModel().clearSelection();

        // Chat window ko khali karo (Blank screen)
        messageList.setItems(null);
        // Label change karo taake user ko pata chale ke kya karna hai
        chatLabel.setText("Select a User");
        updateHeaderIcon("Private");

    }


    /**
     * Deterministically picks a color for a user based on their username.
     * Ensures the same user always gets the same color.
     *
     * @param username The username to colorize.
     * @return A hex color string from the predefined palette.
     */

    private String getUserColor(String username) {
        // Vellum Dark Theme Palette (Designed for #525252 Background)
        // Ye colors soft hain par dark background par saaf dikhte hain
        String[] colors = {
                "#FF8A80", // Soft Red (A)
                "#FF80AB", // Light Pink (B)
                "#EA80FC", // Light Purple (C)
                "#B388FF", // Soft Deep Purple (D)
                "#8C9EFF", // Soft Indigo (E)
                "#82B1FF", // Soft Blue (F)
                "#80D8FF", // Light Blue (G)
                "#84FFFF", // Cyan Accent (H)
                "#A7FFEB", // Teal Accent (I)
                "#B9F6CA", // Mint Green (J)
                "#CCFF90", // Light Lime (K)
                "#FFFF8D", // Soft Yellow (L)
                "#FFE57F", // Soft Amber (M)
                "#FFD180", // Soft Orange (N)
                "#FF9E80", // Deep Orange Accent (O)
                "#F48FB1", // Pink (P)
                "#CE93D8", // Lavender (Q)
                "#9FA8DA", // Pale Blue (R)
                "#90CAF9", // Baby Blue (S)
                "#80CBC4", // Soft Teal (T)
                "#E6EE9C", // Lime Green (U)
                "#FFF59D", // Pale Yellow (V)
                "#FFCC80", // Peach (W)
                "#BCAAA4", // Light Brown (X)
                "#B0BEC5", // Blue Grey (Y)
                "#EF9A9A"  // Salmon Red (Z)
        };

        if (username == null || username.isEmpty()) return "#B0BEC5"; // Default Soft Grey

        // HashCode se color pick karna (Always same color for same user)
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


    /**
     * Creates a custom animated spinning loader using JavaFX Shapes.
     * Used for the file transfer button.
     *
     * @return A StackPane containing the animated arc.
     */
    private StackPane createCustomSpinner() {
        // 1. Create a partial circle (Arc)
        Arc arc = new Arc();
        arc.setRadiusX(20); // Width
        arc.setRadiusY(20); // Height
        arc.setStartAngle(0);
        arc.setLength(270); // 270 degrees (leaves a gap so you see it spinning)
        arc.setType(ArcType.OPEN);
        arc.setFill(null); // No inside color

        // 2. Make it BRIGHT NEON
        arc.setStroke(Color.web("#3B3B3B")); // Neon Green (Change to #00FFFF for Cyan)
        arc.setStrokeWidth(5); // Thicker line for better visibility

        // 3. Add a Glow Effect (Key for brightness)
        DropShadow glow = new DropShadow();
        glow.setColor(Color.web("#3B3B3B")); // Same neon color
        glow.setRadius(20);
        glow.setSpread(0.1); // Makes the glow intense
        arc.setEffect(glow);

        // 4. Create the Animation
        RotateTransition rotate = new RotateTransition(Duration.seconds(1), arc);
        rotate.setByAngle(360);
        rotate.setCycleCount(Animation.INDEFINITE);
        rotate.setInterpolator(javafx.animation.Interpolator.LINEAR);
        rotate.play();

        // 5. Wrap in a Pane and return (Sirf ARC ko wrap karein)
        //Note: Humne yahan StackPane(arc) return kiya hai. Percentage label bahar se add hoga.

        StackPane spinnerContainer = new StackPane(arc);

        // Button ke beech mein aane ke liye size set karein

        spinnerContainer.setPrefSize(50, 50);
        return spinnerContainer;
    }

    /**
     * Clears the chat history for the currently selected conversation.
     * Sends a command to the server to delete history from the database as well.
     */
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

    /**
     * Shows a confirmation dialog to delete a specific message.
     * Handles logic for "Delete for Me" vs "Delete for Everyone".
     *
     * @param msg The message model to be deleted.
     */

    private void showDeleteDialog(MessageModel msg) {
        // LOCK 1: Force Run on UI Thread
        Platform.runLater(() -> {
            try {
                Alert alert = new Alert(Alert.AlertType.CONFIRMATION);
                alert.setTitle("Delete Message");
                alert.setHeaderText("Are you sure?");
                alert.setContentText("This action cannot be undone.");

                // LOCK 2: Null Check for CSS (Crash se bachne ke liye)
                DialogPane dialogPane = alert.getDialogPane();
                java.net.URL cssURL = getClass().getResource("style.css");

                if (cssURL != null) {
                    dialogPane.getStylesheets().add(cssURL.toExternalForm());
                    dialogPane.getStyleClass().add("vellum-dialog");
                } else {
                    System.out.println("⚠️ Warning: style.css not found for Dialog!");
                }

                // --- CUSTOM ICON (From Resources) ---
                try {
                    // 1. Image Load karein (Yahan "/logo.png" apni file ka naam likhein)
                    // Make sure ye file 'resources' folder ke andar ho
                    java.io.InputStream imageStream = getClass().getResourceAsStream("resources/images/logo.png");

                    if (imageStream != null) {
                        javafx.scene.image.ImageView icon = new javafx.scene.image.ImageView(new javafx.scene.image.Image(imageStream));

                        // 2. Size Set karein (Bohot badi image dialog kharab kar degi)
                        icon.setFitHeight(48);
                        icon.setFitWidth(48);

                        // 3. Dialog par set karein
                        alert.setGraphic(icon);
                    } else {
                        System.out.println("Image not found");
                        // Fallback: Agar image na mile to purana wala 'V' dikha do taake khali na lage
                        alert.setGraphic(createAvatar("Vellum", 24));
                    }
                } catch (Exception e) {
                    System.out.println("❌ Icon Error: " + e.getMessage());
                }

                // --- OWNER SETTING ---
                if (chatBarWrapper.getScene() != null && chatBarWrapper.getScene().getWindow() != null) {
                    alert.initOwner(chatBarWrapper.getScene().getWindow());
                }

                // --- BUTTONS ---
                ButtonType btnMe = new ButtonType("Delete for Me");
                ButtonType btnCancel = new ButtonType("Cancel", ButtonBar.ButtonData.CANCEL_CLOSE);
                alert.getButtonTypes().setAll(btnMe, btnCancel);

                long diff = System.currentTimeMillis() - msg.rawTimestamp;
                long twoDaysInMillis = 48L * 60L * 60L * 1000L;

                if (msg.isSelf && diff < twoDaysInMillis && !isAiMode) {
                    ButtonType btnEveryone = new ButtonType("Delete for Everyone");
                    alert.getButtonTypes().add(1, btnEveryone);
                }

                // --- SHOW ---
                alert.showAndWait().ifPresent(type -> {
                    if (type.getText().equals("Delete for Me")) {
                        messageList.getItems().remove(msg);
                        if (msg.id != -1) {
                            try {
                                String deleteType = isAiMode ? "AI" : "REGULAR";
                                client.sendMessage("/deleteMe " + msg.id + " " + deleteType);
                            } catch (Exception e) { e.printStackTrace(); }
                        }
                    }
                    else if (type.getText().equals("Delete for Everyone")) {
                        if (msg.id == -1) {
                            addSystemMessage("Error: Sync required.");
                        } else {
                            try {
                                client.sendMessage("/deleteAll " + msg.id);
                                msg.content = "🚫 This message was deleted";
                                messageList.refresh();
                            } catch (Exception e) { e.printStackTrace(); }
                        }
                    }
                });

            } catch (Exception e) {
                // LOCK 3: Error Catching
                System.err.println("❌ CRITICAL DIALOG ERROR:");
                e.printStackTrace();
            }
        });
    }

    /**
     * Configures the user list CellFactory to display avatars next to names.
     */
    private void setupUserListRendering() {
        usersList.setCellFactory(param -> new ListCell<String>() {
            private HBox hbox = new HBox(12); // Spacing
            private Label nameLabel = new Label();

            {
                hbox.setAlignment(Pos.CENTER_LEFT);
                nameLabel.setStyle("-fx-text-fill: white; -fx-font-size: 14px; -fx-font-family: 'Monospaced';");
                // CSS Class add karo taaki Style.css kaam kare
                getStyleClass().add("user-list-cell");
                setStyle("-fx-background-color: transparent;");
            }

            @Override
            protected void updateItem(String username, boolean empty) {
                super.updateItem(username, empty);

                if (empty || username == null) {
                    setGraphic(null);
                    setText(null);
                } else {
                    nameLabel.setText(username);

                    // 1. Generate Avatar using Helper Method
                    StackPane avatar = createAvatar(username, 18); // Radius 18 (Small for List)

                    // 2. Set HBox
                    hbox.getChildren().clear();
                    hbox.getChildren().addAll(avatar, nameLabel);
                    setGraphic(hbox);
                }
            }
        });
    }

    /**
     * Generates a circular avatar with the user's initial.
     *
     * @param username The name to generate the avatar for.
     * @param radius   The size of the avatar circle.
     * @return A StackPane containing the styled avatar.
     */
    private StackPane createAvatar(String username, int radius) {
        StackPane container = new StackPane();
        javafx.scene.shape.Circle circle = new javafx.scene.shape.Circle(radius);
        Label letterLabel = new Label();

        String cleanName = cleanUserName(username);
        String colorHex = "#FFFFFF"; // Default white
        String letter;

        // Shadow for Glow Effect
        javafx.scene.effect.DropShadow shadow = new javafx.scene.effect.DropShadow();

        // 1. Check if it is a SYSTEM Icon (G, P, AI)
        if (cleanName.equalsIgnoreCase("Global") ||
                cleanName.equalsIgnoreCase("Vellum AI") ||
                cleanName.equalsIgnoreCase("Private")) {
            // A. Letter Logic
            if (cleanName.equalsIgnoreCase("Global")) letter = "G";
            else if (cleanName.equalsIgnoreCase("Private")) letter = "P";
            else letter = "AI";

            // B. Border: Solid White & Thicker
            circle.setStroke(Color.WHITE);
            circle.setStrokeWidth(2.5);

            // C. Fill: White with VERY LOW Opacity (Glass Effect)
            circle.setFill(Color.rgb(255, 255, 255, 0.1));

            // D. Text: Bright White
            double fontSize = (letter.length() > 1) ? (radius - 6) : (radius - 4);
            letterLabel.setStyle("-fx-text-fill: white; -fx-font-weight: bold; -fx-font-size: " + fontSize + "px;");

            // E. Glow: White Glow
            shadow.setColor(Color.rgb(255, 255, 255, 0.7)); // High opacity glow
            shadow.setRadius(20);
            shadow.setSpread(0.4); // Intense glow

        } else {
            // 👤 NORMAL USER (Colored & Solid)
            colorHex = getUserColor(cleanName);
            letter = (cleanName.isEmpty()) ? "?" : cleanName.substring(0, 1).toUpperCase();

            circle.setStroke(Color.web("#525252"));
            circle.setStrokeWidth(2);

            // Solid Fill
            circle.setFill(Color.web(colorHex));

            // Dark Text for Pastel Colors
            letterLabel.setStyle("-fx-text-fill: #333333; -fx-font-weight: bold; -fx-font-size: " + (radius - 3) + "px;");

            // Soft Shadow
            shadow.setColor(Color.rgb(0, 0, 0, 0.3));
            shadow.setRadius(10);
            shadow.setSpread(0.1);
        }

        letterLabel.setText(letter);
        container.setEffect(shadow);
        container.getChildren().addAll(circle, letterLabel);
        return container;
    }


    /**
     * Updates the top header icon (Global/AI/Private) dynamically.
     *
     * @param name The name of the mode or user to display in the header.
     */
    private void updateHeaderIcon(String name) {
        // Radius 22 (Header ke liye thoda bada)
        StackPane newIcon = createAvatar(name, 22);

        // IMPORTANT: Index 2 use kar rahe hain kyunki:
        // Index 0 = ProgressLabel
        // Index 1 = ProgressBar
        // Index 2 = Asli Logo (ImageView)

        if (chatBarWrapper.getChildren().size() > 0) {
            chatBarWrapper.getChildren().set(0, newIcon);
        }
    }

    private void scrollToBottom() {
        Platform.runLater(() -> {
            if (messageList.getItems() != null && !messageList.getItems().isEmpty()) {
                messageList.scrollTo(messageList.getItems().size() - 1);
            }
        });
    }

    /**
     * Determines the currently active chat context.
     *
     * @return "Vellum AI", "Global", or the username of the selected private chat.
     */
    private String getCurrentChatName() {
        if (isAiMode) return "Vellum AI";
        if (isGlobalMode) return "Global";

        // Agar private mode mein hain to selected user ka naam return karo.
        String selected = usersList.getSelectionModel().getSelectedItem();
        if (selected != null) {
            return cleanUserName(selected);
        }
        return null; // Koi bhi chat active nahi hai
    }
}
