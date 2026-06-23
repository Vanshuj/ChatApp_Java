package com.javachat.client;

import com.javachat.client.service.ChatWebSocketService;
import javafx.application.Application;
import javafx.fxml.FXMLLoader;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.stage.Stage;

import java.io.IOException;

/**
 * Entry point for the JavaFX desktop client.
 * Screen flow per App Flow (Document 3): Login/Register -> Room List -> Chat Room.
 */
public class ChatClientApp extends Application {

    private static Stage primaryStage;

    @Override
    public void start(Stage stage) throws IOException {
        primaryStage = stage;
        stage.setTitle("☕ Java Chat");
        stage.setMinWidth(480);
        stage.setMinHeight(560);
        showLoginScreen();
        stage.show();

        stage.setOnCloseRequest(e -> {
            // Best-effort cleanup: leave any active room / close WS before exit
            ChatWebSocketService.getInstance().disconnect();
        });
    }

    public static void showLoginScreen() {
        loadScreen("/fxml/login.fxml", "☕ Java Chat - Login");
    }

    public static void showRoomListScreen() {
        loadScreen("/fxml/room_list.fxml", "☕ Java Chat - Rooms");
    }

    public static void showChatScreen() {
        loadScreen("/fxml/chat.fxml", "☕ Java Chat - " + SessionContext.getInstance().getCurrentRoomName());
    }

    private static void loadScreen(String fxmlPath, String title) {
        try {
            FXMLLoader loader = new FXMLLoader(ChatClientApp.class.getResource(fxmlPath));
            Parent root = loader.load();
            Scene scene = new Scene(root, 480, 640);
            scene.getStylesheets().add(ChatClientApp.class.getResource("/css/styles.css").toExternalForm());
            primaryStage.setTitle(title);
            primaryStage.setScene(scene);
        } catch (IOException e) {
            throw new RuntimeException("Failed to load screen: " + fxmlPath, e);
        }
    }

    public static void main(String[] args) {
        launch(args);
    }
}
