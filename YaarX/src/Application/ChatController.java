import javafx.application.Platform;
import javafx.fxml.FXML;
import javafx.geometry.Pos;
import javafx.scene.control.*;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;

public class ChatController {

    @FXML private ListView<String> messageList;
    @FXML private TextField inputField;
    @FXML private ListView<String> usersList;
    @FXML private Button sendButton;
    @FXML private VBox chatBarWrapper;

    private Client client;

    @FXML
    public void initialize() {

        /* ================================
           CLIENT EVENT HANDLER
        ================================= */

        client = new Client(message -> Platform.runLater(() -> {
            if (message.startsWith("Server : USER_JOIN:")) {
                String user = message.substring("Server : USER_JOIN:".length()).trim();
                Platform.runLater(() -> {
                    if (!usersList.getItems().contains(user)) {
                        usersList.getItems().add(user);
                    }
                });
            }
             else if (message.startsWith("Server : USER_LEFT:")) {
                String user = message.substring("Server : USER_LEFT:".length());
                Platform.runLater(() -> usersList.getItems().remove(user));


            }
            else if (message.startsWith("Server : USER_LIST:")) {
                String list = message.substring("Server : USER_LIST:".length());
                String[] users = list.split(",");
                Platform.runLater(() -> {
                    usersList.getItems().clear();
                    for (String u : users) {
                        String trimmed = u.trim();
                        if (!trimmed.isEmpty() && !usersList.getItems().contains(trimmed)) {
                            usersList.getItems().add(trimmed);
                        }
                    }
                });
            }
            else {
                Platform.runLater(() -> messageList.getItems().add(message));
            }
        }));

        /* ================================
           CONNECT TO SERVER
        ================================= */
        try {
            client.connect("127.0.0.1", 19239);
        } catch (Exception e) {
            messageList.getItems().add("Unable to connect to server!");
        }

        // Add yourself to user list
        usersList.getItems().add("You");

        /* ================================
           USERS LIST STYLE
        ================================= */
        usersList.setCellFactory(list -> new ListCell<String>() {
            @Override
            protected void updateItem(String user, boolean empty) {
                super.updateItem(user, empty);
                if (empty || user == null) {
                    setText(null);
                } else {
                    if (user.equals("You")) {
                        setText("You");
                        setStyle("-fx-font-weight: bold; -fx-text-fill: #57f287;");
                    } else {
                        setText("• " + user);
                        setStyle("-fx-text-fill: #dcddde;");
                    }
                }
            }
        });

        /* ================================
           MESSAGE LIST BUBBLES
        ================================= */
        messageList.setCellFactory(list -> new ListCell<String>() {
            @Override
            protected void updateItem(String message, boolean empty) {
                super.updateItem(message, empty);

                if (empty || message == null) {
                    setText(null);
                    setGraphic(null);
                } else {
                    Label label = new Label(message);
                    label.setWrapText(true);
                    label.setMaxWidth(400); // Max bubble width

                    HBox hbox = new HBox(label);

                    if (message.startsWith("You:")) {
                        // Right-aligned bubble
                        hbox.setAlignment(Pos.CENTER_RIGHT);
                        label.setStyle("-fx-background-color: #57f287; -fx-text-fill: white; " +
                                "-fx-padding: 5 10 5 10; -fx-background-radius: 10;");
                    } else {
                        // Left-aligned bubble
                        hbox.setAlignment(Pos.CENTER_LEFT);
                        label.setStyle("-fx-background-color: #2f3136; -fx-text-fill: #dcddde; " +
                                "-fx-padding: 5 10 5 10; -fx-background-radius: 10;");
                    }

                    setGraphic(hbox);
                }
            }
        });

        /* ================================
           ENTER = SEND, SHIFT+ENTER = NEWLINE
        ================================= */
        inputField.addEventFilter(KeyEvent.KEY_PRESSED, event -> {
            if (event.getCode() == KeyCode.ENTER) {
                if (event.isShiftDown()) {
                    int pos = inputField.getCaretPosition();
                    inputField.insertText(pos, "\n");
                    inputField.positionCaret(pos + 1);
                } else {
                    event.consume();
                    Platform.runLater(this::sendMessage);
                }
            }
        });

        /* ================================
           SEND BUTTON VISIBILITY
        ================================= */
        inputField.textProperty().addListener((o, oldValue, newValue) -> {
            boolean hasText = !newValue.trim().isEmpty();
            sendButton.setVisible(hasText);
            sendButton.setManaged(hasText);
        });
        sendButton.setVisible(false);
        sendButton.setManaged(false);

        /* ================================
           CHAT BAR WIDTH RESPONSIVE
        ================================= */
        chatBarWrapper.sceneProperty().addListener((obs, oldScene, newScene) -> {
            if (newScene != null) {
                newScene.widthProperty().addListener((obsWidth, oldWidth, newWidth) -> {
                    double sceneWidth = newWidth.doubleValue();
                    double maxWidth;

                    if (sceneWidth < 500) maxWidth = sceneWidth - 40;
                    else if (sceneWidth < 900) maxWidth = 500;
                    else maxWidth = 700;

                    chatBarWrapper.setMaxWidth(maxWidth);
                });

                double initialWidth = newScene.getWidth();
                chatBarWrapper.setMaxWidth(initialWidth < 500 ? initialWidth - 40 : Math.min(initialWidth, 700));
            }
        });
    }

    /* ================================
       SEND MESSAGE FUNCTION
    ================================= */
    @FXML
    private void sendMessage() {
        String text = inputField.getText().trim();
        if (text.isEmpty()) return;

        try {
            client.sendMessage(text); // send to server
            messageList.getItems().add("You: " + text); // add locally

            inputField.clear();
        } catch (Exception e) {
            if (!(text.contains("/")|| !(text.contains(":"))))
            messageList.getItems().add("Failed to send message!");
            inputField.clear();
        }
    }
}
