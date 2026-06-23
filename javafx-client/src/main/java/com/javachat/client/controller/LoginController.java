package com.javachat.client.controller;

import com.javachat.client.ChatClientApp;
import com.javachat.client.SessionContext;
import com.javachat.client.model.AuthResponse;
import com.javachat.client.service.ApiService;
import javafx.application.Platform;
import javafx.fxml.FXML;
import javafx.scene.control.Label;
import javafx.scene.control.PasswordField;
import javafx.scene.control.TextField;

public class LoginController {

    @FXML private TextField loginUsernameField;
    @FXML private PasswordField loginPasswordField;
    @FXML private Label loginErrorLabel;

    @FXML private TextField registerUsernameField;
    @FXML private PasswordField registerPasswordField;
    @FXML private PasswordField registerConfirmField;
    @FXML private Label registerErrorLabel;

    private final ApiService apiService = new ApiService();

    @FXML
    public void handleLogin() {
        hideError(loginErrorLabel);
        String username = loginUsernameField.getText().trim();
        String password = loginPasswordField.getText();

        if (username.isEmpty() || password.isEmpty()) {
            showError(loginErrorLabel, "Username and password are required");
            return;
        }

        new Thread(() -> {
            try {
                AuthResponse resp = apiService.login(username, password);
                onAuthSuccess(resp);
            } catch (Exception e) {
                Platform.runLater(() -> showError(loginErrorLabel, e.getMessage()));
            }
        }).start();
    }

    @FXML
    public void handleRegister() {
        hideError(registerErrorLabel);
        String username = registerUsernameField.getText().trim();
        String password = registerPasswordField.getText();
        String confirm = registerConfirmField.getText();

        if (username.isEmpty() || password.isEmpty()) {
            showError(registerErrorLabel, "Username and password are required");
            return;
        }
        if (!password.equals(confirm)) {
            showError(registerErrorLabel, "Passwords do not match");
            return;
        }

        new Thread(() -> {
            try {
                AuthResponse resp = apiService.register(username, password);
                onAuthSuccess(resp);
            } catch (Exception e) {
                Platform.runLater(() -> showError(registerErrorLabel, e.getMessage()));
            }
        }).start();
    }

    private void onAuthSuccess(AuthResponse resp) {
        SessionContext.getInstance().setToken(resp.token);
        SessionContext.getInstance().setUsername(resp.username);
        Platform.runLater(ChatClientApp::showRoomListScreen);
    }

    private void showError(Label label, String message) {
        label.setText(message);
        label.setVisible(true);
        label.setManaged(true);
    }

    private void hideError(Label label) {
        label.setVisible(false);
        label.setManaged(false);
    }
}
