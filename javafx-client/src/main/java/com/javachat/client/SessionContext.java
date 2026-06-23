package com.javachat.client;

/** Holds in-memory session state: JWT token, username, current room. Singleton for simplicity. */
public class SessionContext {

    private static final SessionContext INSTANCE = new SessionContext();

    private String token;
    private String username;
    private Long currentRoomId;
    private String currentRoomName;

    private SessionContext() {}

    public static SessionContext getInstance() {
        return INSTANCE;
    }

    public String getToken() { return token; }
    public void setToken(String token) { this.token = token; }

    public String getUsername() { return username; }
    public void setUsername(String username) { this.username = username; }

    public Long getCurrentRoomId() { return currentRoomId; }
    public void setCurrentRoomId(Long currentRoomId) { this.currentRoomId = currentRoomId; }

    public String getCurrentRoomName() { return currentRoomName; }
    public void setCurrentRoomName(String currentRoomName) { this.currentRoomName = currentRoomName; }

    public void clear() {
        this.token = null;
        this.username = null;
        this.currentRoomId = null;
        this.currentRoomName = null;
    }
}
