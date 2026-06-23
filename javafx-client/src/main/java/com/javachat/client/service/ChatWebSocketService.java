package com.javachat.client.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.javachat.client.model.ChatMessageEvent;
import com.javachat.client.model.HistoryEvent;
import com.javachat.client.model.OnlineUsersEvent;
import org.java_websocket.client.WebSocketClient;
import org.java_websocket.handshake.ServerHandshake;

import java.net.URI;
import java.util.function.Consumer;

/**
 * Minimal STOMP 1.1 client implemented over the raw Java-WebSocket library, talking to the
 * same Spring STOMP broker (/ws/chat) the web client uses via SockJS. We hand-build STOMP
 * frames (CONNECT, SUBSCRIBE, SEND) since pulling in a full STOMP client lib is unnecessary
 * for this app's small frame surface.
 */
public class ChatWebSocketService {

    private static final ChatWebSocketService INSTANCE = new ChatWebSocketService();
    private static final String WS_URL = "ws://localhost:8080/ws/chat";

    private WebSocketClient client;
    private final ObjectMapper mapper = new ObjectMapper();

    private Consumer<ChatMessageEvent> onChatEvent;
    private Consumer<OnlineUsersEvent> onPresenceEvent;
    private Consumer<HistoryEvent> onHistoryEvent;
    private Runnable onConnected;
    private Consumer<String> onError;

    private Long currentRoomId;
    private int subscriptionCounter = 0;

    private ChatWebSocketService() {}

    public static ChatWebSocketService getInstance() {
        return INSTANCE;
    }

    public void setOnChatEvent(Consumer<ChatMessageEvent> cb) { this.onChatEvent = cb; }
    public void setOnPresenceEvent(Consumer<OnlineUsersEvent> cb) { this.onPresenceEvent = cb; }
    public void setOnHistoryEvent(Consumer<HistoryEvent> cb) { this.onHistoryEvent = cb; }
    public void setOnConnected(Runnable cb) { this.onConnected = cb; }
    public void setOnError(Consumer<String> cb) { this.onError = cb; }

    public void connectAndJoin(Long roomId, String username) {
        this.currentRoomId = roomId;
        try {
            client = new WebSocketClient(new URI(WS_URL)) {
                @Override
                public void onOpen(ServerHandshake handshakedata) {
                    ChatWebSocketService.this.sendFrame("CONNECT", "accept-version:1.1,1.2\nheart-beat:0,0", "");
                }

                @Override
                public void onMessage(String message) {
                    handleStompFrame(message, roomId, username);
                }

                @Override
                public void onClose(int code, String reason, boolean remote) {
                    // no-op; UI shows "connection lost" only on explicit error
                }

                @Override
                public void onError(Exception ex) {
                    if (onError != null) onError.accept(ex.getMessage());
                }
            };
            client.connectBlocking();
        } catch (Exception e) {
            if (onError != null) onError.accept(e.getMessage());
        }
    }

    private void handleStompFrame(String raw, Long roomId, String username) {
        String command = raw.split("\n", 2)[0];

        if (command.startsWith("CONNECTED")) {
            // Subscribe to room broadcast + presence channel, then send JOIN_ROOM
            subscribe("/topic/room/" + roomId);
            subscribe("/topic/room/" + roomId + "/users");
            if (onConnected != null) onConnected.run();

            try {
                String joinPayload = mapper.writeValueAsString(new JoinPayload(username));
                sendFrame("SEND", "destination:/app/chat.join/" + roomId + "\ncontent-type:application/json", joinPayload);
            } catch (Exception e) {
                if (onError != null) onError.accept(e.getMessage());
            }
            return;
        }

        if (command.startsWith("MESSAGE")) {
            int bodyStart = raw.indexOf("\n\n");
            String body = bodyStart >= 0 ? raw.substring(bodyStart + 2).replace("\0", "").trim() : "";
            if (body.isEmpty()) return;

            try {
                if (body.contains("\"type\":\"HISTORY\"")) {
                    HistoryEvent ev = mapper.readValue(body, HistoryEvent.class);
                    if (onHistoryEvent != null) onHistoryEvent.accept(ev);
                } else if (body.contains("\"type\":\"ONLINE_USERS\"")) {
                    OnlineUsersEvent ev = mapper.readValue(body, OnlineUsersEvent.class);
                    if (onPresenceEvent != null) onPresenceEvent.accept(ev);
                } else {
                    ChatMessageEvent ev = mapper.readValue(body, ChatMessageEvent.class);
                    if (onChatEvent != null) onChatEvent.accept(ev);
                }
            } catch (Exception e) {
                if (onError != null) onError.accept("Failed to parse server message: " + e.getMessage());
            }
            return;
        }

        if (command.startsWith("ERROR")) {
            if (onError != null) onError.accept(raw);
        }
    }

    private void subscribe(String destination) {
        subscriptionCounter++;
        sendFrame("SUBSCRIBE", "id:sub-" + subscriptionCounter + "\ndestination:" + destination, "");
    }

    public void sendChatMessage(String content) {
        if (client == null || currentRoomId == null) return;
        try {
            String payload = mapper.writeValueAsString(new ChatSendPayload(content));
            sendFrame("SEND", "destination:/app/chat.send/" + currentRoomId + "\ncontent-type:application/json", payload);
        } catch (Exception e) {
            if (onError != null) onError.accept(e.getMessage());
        }
    }

    public void leaveRoom() {
        if (client == null || currentRoomId == null) return;
        sendFrame("SEND", "destination:/app/chat.leave/" + currentRoomId + "\ncontent-type:application/json", "{}");
    }

    public void disconnect() {
        try {
            if (client != null && client.isOpen()) {
                leaveRoom();
                sendFrame("DISCONNECT", "", "");
                client.close();
            }
        } catch (Exception ignored) {
        } finally {
            client = null;
            currentRoomId = null;
        }
    }

    private void sendFrame(String command, String headers, String body) {
        if (client == null) return;
        StringBuilder frame = new StringBuilder();
        frame.append(command).append("\n");
        if (!headers.isEmpty()) frame.append(headers).append("\n");
        frame.append("\n").append(body).append("\0");
        client.send(frame.toString());
    }

    // Minimal payload classes for outbound JSON
    private static class JoinPayload {
        public String username;
        public JoinPayload(String username) { this.username = username; }
    }

    private static class ChatSendPayload {
        public String content;
        public ChatSendPayload(String content) { this.content = content; }
    }
}
