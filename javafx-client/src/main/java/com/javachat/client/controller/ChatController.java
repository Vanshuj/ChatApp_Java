package com.javachat.client.controller;

import com.javachat.client.ChatClientApp;
import com.javachat.client.SessionContext;
import com.javachat.client.model.ChatMessageEvent;
import com.javachat.client.model.HistoryEvent;
import com.javachat.client.model.OnlineUsersEvent;
import com.javachat.client.service.ChatWebSocketService;
import javafx.application.Platform;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.fxml.FXML;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Label;
import javafx.scene.control.ListView;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.TextField;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;

import java.time.format.DateTimeFormatter;

public class ChatController {

    @FXML private Label roomNameLabel;
    @FXML private Label usernameLabel;
    @FXML private Label onlineCountLabel;
    @FXML private ListView<String> onlineUsersListView;
    @FXML private VBox messagesBox;
    @FXML private ScrollPane messagesScrollPane;
    @FXML private TextField messageInputField;

    private final ChatWebSocketService wsService = ChatWebSocketService.getInstance();
    private final ObservableList<String> onlineUsers = FXCollections.observableArrayList();
    private String currentUsername;
    private Long currentRoomId;

    @FXML
    public void initialize() {
        currentUsername = SessionContext.getInstance().getUsername();
        currentRoomId = SessionContext.getInstance().getCurrentRoomId();

        roomNameLabel.setText("# " + SessionContext.getInstance().getCurrentRoomName());
        usernameLabel.setText("👤 " + currentUsername);
        onlineCountLabel.setText("Online: 0");
        onlineUsersListView.setItems(onlineUsers);

        wireWebSocketCallbacks();
        wsService.connectAndJoin(currentRoomId, currentUsername);
    }

    private void wireWebSocketCallbacks() {
        wsService.setOnHistoryEvent(this::onHistory);
        wsService.setOnChatEvent(this::onChatEvent);
        wsService.setOnPresenceEvent(this::onPresence);
        wsService.setOnError(msg -> Platform.runLater(() -> appendSystemMessage("Error: " + msg)));
    }

    private void onHistory(HistoryEvent event) {
        Platform.runLater(() -> {
            if (event.messages != null) {
                event.messages.forEach(this::renderMessage);
            }
            scrollToBottom();
        });
    }

    private void onChatEvent(ChatMessageEvent event) {
        Platform.runLater(() -> {
            renderMessage(event);
            scrollToBottom();
        });
    }

    private void onPresence(OnlineUsersEvent event) {
        Platform.runLater(() -> {
            onlineCountLabel.setText("Online: " + event.count);
            onlineUsers.setAll(event.onlineUsers);
        });
    }

    private void renderMessage(ChatMessageEvent event) {
        if ("USER_JOINED".equals(event.type) || "USER_LEFT".equals(event.type)) {
            appendSystemMessage("* " + event.content + " *");
            return;
        }

        boolean isSent = currentUsername.equals(event.username);

        VBox bubbleBox = new VBox(2);
        Label contentLabel = new Label((isSent ? "" : event.username + ": ") + event.content);
        contentLabel.setWrapText(true);
        contentLabel.getStyleClass().add(isSent ? "chat-bubble-sent" : "chat-bubble-received");
        contentLabel.setPadding(new Insets(8, 14, 8, 14));
        contentLabel.setMaxWidth(320);

        Label timeLabel = new Label(formatTime(event.sentAt));
        timeLabel.getStyleClass().add("message-meta");

        bubbleBox.getChildren().addAll(contentLabel, timeLabel);
        bubbleBox.setAlignment(isSent ? Pos.CENTER_RIGHT : Pos.CENTER_LEFT);

        HBox row = new HBox(bubbleBox);
        row.setAlignment(isSent ? Pos.CENTER_RIGHT : Pos.CENTER_LEFT);

        messagesBox.getChildren().add(row);
    }

    private void appendSystemMessage(String text) {
        Label label = new Label(text);
        label.getStyleClass().add("system-message");
        HBox row = new HBox(label);
        row.setAlignment(Pos.CENTER);
        messagesBox.getChildren().add(row);
        scrollToBottom();
    }

    private void scrollToBottom() {
        messagesScrollPane.layout();
        messagesScrollPane.setVvalue(1.0);
    }

    private String formatTime(String isoString) {
        if (isoString == null) return "";
        try {
            java.time.LocalDateTime dt = java.time.LocalDateTime.parse(isoString);
            return dt.format(DateTimeFormatter.ofPattern("HH:mm"));
        } catch (Exception e) {
            return "";
        }
    }

    @FXML
    public void handleSend() {
        String content = messageInputField.getText().trim();
        if (content.isEmpty()) return;
        wsService.sendChatMessage(content);
        messageInputField.clear();
    }

    @FXML
    public void handleLeave() {
        wsService.disconnect();
        SessionContext.getInstance().setCurrentRoomId(null);
        SessionContext.getInstance().setCurrentRoomName(null);
        ChatClientApp.showRoomListScreen();
    }
}
