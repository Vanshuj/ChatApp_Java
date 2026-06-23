package com.javachat.client.controller;

import com.javachat.client.ChatClientApp;
import com.javachat.client.SessionContext;
import com.javachat.client.model.RoomInfo;
import com.javachat.client.service.ApiService;
import javafx.application.Platform;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.fxml.FXML;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.ListView;
import javafx.scene.control.TextField;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;

import java.util.List;

public class RoomListController {

    @FXML private Label usernameLabel;
    @FXML private ListView<RoomInfo> roomListView;
    @FXML private TextField newRoomNameField;
    @FXML private TextField newRoomDescField;
    @FXML private Label roomsErrorLabel;

    private final ApiService apiService = new ApiService();
    private final ObservableList<RoomInfo> rooms = FXCollections.observableArrayList();

    @FXML
    public void initialize() {
        usernameLabel.setText("👤 " + SessionContext.getInstance().getUsername());
        roomListView.setItems(rooms);
        roomListView.setCellFactory(lv -> new RoomCell());
        loadRooms();
    }

    private void loadRooms() {
        new Thread(() -> {
            try {
                List<RoomInfo> result = apiService.getRooms();
                Platform.runLater(() -> {
                    rooms.setAll(result);
                    hideError();
                });
            } catch (Exception e) {
                Platform.runLater(() -> showError(e.getMessage()));
            }
        }).start();
    }

    @FXML
    public void handleRefresh() {
        loadRooms();
    }

    @FXML
    public void handleLogout() {
        SessionContext.getInstance().clear();
        ChatClientApp.showLoginScreen();
    }

    @FXML
    public void handleCreateRoom() {
        String name = newRoomNameField.getText().trim();
        String desc = newRoomDescField.getText().trim();

        if (name.isEmpty()) {
            showError("Room name is required");
            return;
        }

        new Thread(() -> {
            try {
                apiService.createRoom(name, desc);
                Platform.runLater(() -> {
                    newRoomNameField.clear();
                    newRoomDescField.clear();
                    loadRooms();
                });
            } catch (Exception e) {
                Platform.runLater(() -> showError(e.getMessage()));
            }
        }).start();
    }

    private void joinRoom(RoomInfo room) {
        SessionContext.getInstance().setCurrentRoomId(room.id);
        SessionContext.getInstance().setCurrentRoomName(room.name);
        ChatClientApp.showChatScreen();
    }

    private void showError(String message) {
        roomsErrorLabel.setText(message);
        roomsErrorLabel.setVisible(true);
        roomsErrorLabel.setManaged(true);
    }

    private void hideError() {
        roomsErrorLabel.setVisible(false);
        roomsErrorLabel.setManaged(false);
    }

    /** Custom list cell rendering each room as a card with a JOIN button. */
    private class RoomCell extends ListCell<RoomInfo> {
        @Override
        protected void updateItem(RoomInfo room, boolean empty) {
            super.updateItem(room, empty);
            if (empty || room == null) {
                setGraphic(null);
                return;
            }

            VBox infoBox = new VBox(2);
            Label nameLabel = new Label("💬 # " + room.name);
            nameLabel.getStyleClass().add("room-card-title");
            Label descLabel = new Label(room.description == null || room.description.isEmpty()
                    ? "No description" : room.description);
            descLabel.getStyleClass().add("room-card-desc");
            Label countsLabel = new Label(room.memberCount + " members · " + room.onlineCount + " online");
            countsLabel.getStyleClass().add("room-card-counts");
            infoBox.getChildren().addAll(nameLabel, descLabel, countsLabel);

            Button joinBtn = new Button("JOIN");
            joinBtn.getStyleClass().add("primary-button");
            joinBtn.setOnAction(e -> joinRoom(room));

            HBox row = new HBox(12, infoBox, joinBtn);
            row.setAlignment(javafx.geometry.Pos.CENTER_LEFT);
            HBox.setHgrow(infoBox, Priority.ALWAYS);
            row.getStyleClass().add("room-card");
            row.setPadding(new javafx.geometry.Insets(10));

            setGraphic(row);
        }
    }
}
