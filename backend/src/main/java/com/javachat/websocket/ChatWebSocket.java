package com.javachat.websocket;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.javachat.model.Message;
import com.javachat.model.Room;
import com.javachat.model.User;
import com.javachat.repository.JsonStorageManager;

import jakarta.websocket.*;
import jakarta.websocket.server.PathParam;
import jakarta.websocket.server.ServerEndpoint;

import java.io.IOException;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

@ServerEndpoint(value = "/chat/{username}")
public class ChatWebSocket {
    private static final Map<String, Session> activeSessions = new ConcurrentHashMap<>();
    private final JsonStorageManager storage = JsonStorageManager.getInstance();
    private final Gson gson = new Gson();

    @OnOpen
    public void onOpen(Session session, @PathParam("username") String username) {
        // Basic check if blocked
        User user = storage.getUser(username);
        if (user != null && user.isBlocked()) {
            sendError(session, "User is blocked");
            try {
                session.close();
            } catch (IOException e) {
                // ignore
            }
            return;
        }

        // We don't mark as authenticated until LOGIN or REGISTER message is processed
        session.getUserProperties().put("username", username);
        session.getUserProperties().put("authenticated", false);
    }

    @OnMessage
    public void onMessage(String messageStr, Session session) {
        try {
            JsonObject msg = gson.fromJson(messageStr, JsonObject.class);
            if (msg == null || !msg.has("type")) {
                sendError(session, "Invalid message format");
                return;
            }

            String type = msg.get("type").getAsString();
            boolean authenticated = (boolean) session.getUserProperties().getOrDefault("authenticated", false);

            if (!authenticated) {
                if ("LOGIN".equals(type)) {
                    handleLogin(session, msg);
                } else if ("REGISTER".equals(type)) {
                    handleRegister(session, msg);
                } else {
                    sendError(session, "Not authenticated. Please log in or register first.");
                }
                return;
            }

            // User is authenticated, check if they got blocked in the meantime
            String username = (String) session.getUserProperties().get("username");
            User user = storage.getUser(username);
            if (user == null || user.isBlocked()) {
                sendError(session, "Account is blocked or deleted");
                activeSessions.remove(username.toLowerCase());
                session.close();
                broadcastOnlineUsers();
                return;
            }

            switch (type) {
                case "JOIN_ROOM":
                    handleJoinRoom(session, msg, username);
                    break;
                case "LEAVE_ROOM":
                    handleLeaveRoom(session, msg, username);
                    break;
                case "SEND_MESSAGE":
                    handleSendMessage(session, msg, username);
                    break;
                case "GET_ROOMS":
                    sendRoomList(session);
                    break;
                case "GET_HISTORY":
                    handleGetHistory(session, msg);
                    break;
                case "GET_USERS":
                    handleGetUsers(session);
                    break;
                case "BLOCK_USER":
                    handleBlockUser(session, msg);
                    break;
                case "UNBLOCK_USER":
                    handleUnblockUser(session, msg);
                    break;
                case "CREATE_ROOM":
                    handleCreateRoom(session, msg);
                    break;
                case "DELETE_ROOM":
                    handleDeleteRoom(session, msg);
                    break;
                case "GET_ROOM_MEMBERS":
                    handleGetRoomMembers(session, msg);
                    break;
                default:
                    sendError(session, "Unknown message type: " + type);
            }
        } catch (Exception e) {
            sendError(session, "Error processing message: " + e.getMessage());
        }
    }

    @OnClose
    public void onClose(Session session) {
        String username = (String) session.getUserProperties().get("username");
        boolean authenticated = (boolean) session.getUserProperties().getOrDefault("authenticated", false);

        if (username != null && authenticated) {
            activeSessions.remove(username.toLowerCase());
            
            // If they were in a room, announce leave
            String currentRoom = (String) session.getUserProperties().get("currentRoom");
            if (currentRoom != null) {
                broadcastUserLeft(currentRoom, username);
            }

            broadcastOnlineUsers();
        }
    }

    @OnError
    public void onError(Session session, Throwable throwable) {
        System.err.println("WebSocket Error on session " + (session != null ? session.getId() : "null") + ": " + throwable.getMessage());
    }

    // --- Message Handlers ---

    private void handleLogin(Session session, JsonObject msg) {
        String username = msg.has("username") ? msg.get("username").getAsString() : (String) session.getUserProperties().get("username");
        String password = msg.has("password") ? msg.get("password").getAsString() : "";

        User user = storage.getUser(username);
        if (user == null) {
            sendError(session, "User not found");
            return;
        }

        if (user.isBlocked()) {
            sendError(session, "User is blocked");
            return;
        }

        if (!user.getPassword().equals(password)) {
            sendError(session, "Invalid password");
            return;
        }

        // Authenticated!
        session.getUserProperties().put("username", user.getUsername());
        session.getUserProperties().put("role", user.getRole());
        session.getUserProperties().put("authenticated", true);

        // Force logout any existing connection
        Session oldSession = activeSessions.get(user.getUsername().toLowerCase());
        if (oldSession != null && oldSession.isOpen()) {
            try {
                sendError(oldSession, "Logged in from another location");
                oldSession.close();
            } catch (IOException e) {
                // ignore
            }
        }

        activeSessions.put(user.getUsername().toLowerCase(), session);

        // Send login success
        JsonObject resp = new JsonObject();
        resp.addProperty("type", "LOGIN_SUCCESS");
        JsonObject payload = new JsonObject();
        payload.addProperty("username", user.getUsername());
        payload.addProperty("role", user.getRole());
        resp.add("payload", payload);
        sendMessage(session, resp);

        // Send rooms list
        sendRoomList(session);

        // Broadcast updated online users
        broadcastOnlineUsers();
    }

    private void handleRegister(Session session, JsonObject msg) {
        String username = msg.has("username") ? msg.get("username").getAsString() : "";
        String password = msg.has("password") ? msg.get("password").getAsString() : "";

        if (username.isEmpty() || password.isEmpty()) {
            sendError(session, "Username and password are required");
            return;
        }

        User existing = storage.getUser(username);
        if (existing != null) {
            sendError(session, "Username already exists");
            return;
        }

        User newUser = new User(username, password, "USER", false);
        storage.addUser(newUser);

        // Send register success
        JsonObject resp = new JsonObject();
        resp.addProperty("type", "REGISTER_SUCCESS");
        JsonObject payload = new JsonObject();
        payload.addProperty("username", username);
        resp.add("payload", payload);
        sendMessage(session, resp);

        // Log them in automatically
        JsonObject loginMsg = new JsonObject();
        loginMsg.addProperty("type", "LOGIN");
        loginMsg.addProperty("username", username);
        loginMsg.addProperty("password", password);
        handleLogin(session, loginMsg);
    }

    private void handleJoinRoom(Session session, JsonObject msg, String username) {
        if (!msg.has("room")) {
            sendError(session, "Room name is required");
            return;
        }
        String roomName = msg.get("room").getAsString();
        Room room = storage.getRoom(roomName);
        if (room == null) {
            sendError(session, "Room not found");
            return;
        }

        // Leave existing room if any
        String currentRoom = (String) session.getUserProperties().get("currentRoom");
        if (currentRoom != null) {
            broadcastUserLeft(currentRoom, username);
        }

        // Join new room
        room.getMembers().add(username);
        storage.saveDatabase();

        session.getUserProperties().put("currentRoom", roomName);

        // Send HISTORY to this client
        sendRoomHistory(session, room);

        // Broadcast USER_JOINED to room
        broadcastUserJoined(roomName, username);

        // Send updated ROOM_LIST to everyone (to refresh memberCounts)
        broadcastRoomList();
    }

    private void handleLeaveRoom(Session session, JsonObject msg, String username) {
        String currentRoom = (String) session.getUserProperties().get("currentRoom");
        if (currentRoom == null) return;

        broadcastUserLeft(currentRoom, username);
        session.getUserProperties().remove("currentRoom");

        sendRoomList(session);
        broadcastRoomList();
    }

    private void handleSendMessage(Session session, JsonObject msg, String username) {
        if (!msg.has("room") || !msg.has("content")) {
            sendError(session, "Room and content are required");
            return;
        }
        String roomName = msg.get("room").getAsString();
        String content = msg.get("content").getAsString();

        Room room = storage.getRoom(roomName);
        if (room == null) {
            sendError(session, "Room not found");
            return;
        }

        String timestamp = LocalDateTime.now().format(DateTimeFormatter.ISO_LOCAL_DATE_TIME);
        Message message = new Message(username, content, roomName, timestamp);
        storage.addMessage(roomName, message);

        // Broadcast to everyone in the room
        JsonObject resp = new JsonObject();
        resp.addProperty("type", "MESSAGE");
        JsonObject payload = new JsonObject();
        payload.addProperty("sender", username);
        payload.addProperty("content", content);
        payload.addProperty("room", roomName);
        payload.addProperty("timestamp", timestamp);
        resp.add("payload", payload);

        broadcastToRoom(roomName, resp);
    }

    private void handleGetHistory(Session session, JsonObject msg) {
        if (!msg.has("room")) {
            sendError(session, "Room is required");
            return;
        }
        String roomName = msg.get("room").getAsString();
        Room room = storage.getRoom(roomName);
        if (room == null) {
            sendError(session, "Room not found");
            return;
        }
        sendRoomHistory(session, room);
    }

    private void handleGetUsers(Session session) {
        if (!isAdmin(session)) {
            sendError(session, "Unauthorized");
            return;
        }
        sendUserList(session);
    }

    private void handleBlockUser(Session session, JsonObject msg) {
        if (!isAdmin(session)) {
            sendError(session, "Unauthorized");
            return;
        }
        if (!msg.has("username")) {
            sendError(session, "Username is required");
            return;
        }
        String targetUser = msg.get("username").getAsString();
        User user = storage.getUser(targetUser);
        if (user == null) {
            sendError(session, "User not found");
            return;
        }

        user.setBlocked(true);
        storage.updateUser(user);

        // Send confirmation to admin
        JsonObject resp = new JsonObject();
        resp.addProperty("type", "USER_BLOCKED");
        JsonObject payload = new JsonObject();
        payload.addProperty("username", targetUser);
        resp.add("payload", payload);
        sendMessage(session, resp);

        // Disconnect target user if online
        Session targetSession = activeSessions.get(targetUser.toLowerCase());
        if (targetSession != null && targetSession.isOpen()) {
            sendError(targetSession, "Your account has been blocked by administrator");
            try {
                targetSession.close();
            } catch (IOException e) {
                // ignore
            }
            activeSessions.remove(targetUser.toLowerCase());
        }

        broadcastUserListToAdmins();
        broadcastOnlineUsers();
    }

    private void handleUnblockUser(Session session, JsonObject msg) {
        if (!isAdmin(session)) {
            sendError(session, "Unauthorized");
            return;
        }
        if (!msg.has("username")) {
            sendError(session, "Username is required");
            return;
        }
        String targetUser = msg.get("username").getAsString();
        User user = storage.getUser(targetUser);
        if (user == null) {
            sendError(session, "User not found");
            return;
        }

        user.setBlocked(false);
        storage.updateUser(user);

        // Send confirmation to admin
        JsonObject resp = new JsonObject();
        resp.addProperty("type", "USER_UNBLOCKED");
        JsonObject payload = new JsonObject();
        payload.addProperty("username", targetUser);
        resp.add("payload", payload);
        sendMessage(session, resp);

        broadcastUserListToAdmins();
    }

    private void handleCreateRoom(Session session, JsonObject msg) {
        if (!isAdmin(session)) {
            sendError(session, "Unauthorized");
            return;
        }
        if (!msg.has("room")) {
            sendError(session, "Room name is required");
            return;
        }
        String roomName = msg.get("room").getAsString();
        if (storage.getRoom(roomName) != null) {
            sendError(session, "Room already exists");
            return;
        }

        Room newRoom = new Room(roomName, new HashSet<>(), new ArrayList<>());
        storage.addRoom(newRoom);

        JsonObject resp = new JsonObject();
        resp.addProperty("type", "ROOM_CREATED");
        JsonObject payload = new JsonObject();
        payload.addProperty("room", roomName);
        resp.add("payload", payload);
        sendMessage(session, resp);

        broadcastRoomList();
        broadcastRoomListToAdmins();
    }

    private void handleDeleteRoom(Session session, JsonObject msg) {
        if (!isAdmin(session)) {
            sendError(session, "Unauthorized");
            return;
        }
        if (!msg.has("room")) {
            sendError(session, "Room name is required");
            return;
        }
        String roomName = msg.get("room").getAsString();
        if (storage.getRoom(roomName) == null) {
            sendError(session, "Room not found");
            return;
        }

        storage.deleteRoom(roomName);

        JsonObject resp = new JsonObject();
        resp.addProperty("type", "ROOM_DELETED");
        JsonObject payload = new JsonObject();
        payload.addProperty("room", roomName);
        resp.add("payload", payload);
        sendMessage(session, resp);

        // Displace anyone in this room
        for (Session s : activeSessions.values()) {
            String currRoom = (String) s.getUserProperties().get("currentRoom");
            if (roomName.equals(currRoom)) {
                s.getUserProperties().remove("currentRoom");
                sendError(s, "The room you were in has been deleted");
                sendRoomList(s);
            }
        }

        broadcastRoomList();
        broadcastRoomListToAdmins();
    }

    private void handleGetRoomMembers(Session session, JsonObject msg) {
        if (!isAdmin(session)) {
            sendError(session, "Unauthorized");
            return;
        }
        if (!msg.has("room")) {
            sendError(session, "Room name is required");
            return;
        }
        String roomName = msg.get("room").getAsString();
        Room room = storage.getRoom(roomName);
        if (room == null) {
            sendError(session, "Room not found");
            return;
        }

        JsonObject resp = new JsonObject();
        resp.addProperty("type", "ROOM_MEMBERS");
        JsonObject payload = new JsonObject();
        payload.addProperty("room", roomName);
        JsonArray members = new JsonArray();
        for (String m : room.getMembers()) {
            members.add(m);
        }
        payload.add("members", members);
        resp.add("payload", payload);
        sendMessage(session, resp);
    }

    // --- Helper Methods & Broadcasts ---

    private boolean isAdmin(Session session) {
        String role = (String) session.getUserProperties().get("role");
        return "ADMIN".equals(role);
    }

    private void sendRoomList(Session session) {
        JsonObject resp = new JsonObject();
        resp.addProperty("type", "ROOM_LIST");
        JsonObject payload = new JsonObject();
        JsonArray roomsArr = new JsonArray();

        for (Room r : storage.getRooms()) {
            JsonObject roomObj = new JsonObject();
            roomObj.addProperty("name", r.getName());
            roomObj.addProperty("memberCount", r.getMembers().size());
            roomsArr.add(roomObj);
        }
        payload.add("rooms", roomsArr);
        resp.add("payload", payload);
        sendMessage(session, resp);
    }

    private void sendRoomHistory(Session session, Room room) {
        JsonObject resp = new JsonObject();
        resp.addProperty("type", "HISTORY");
        JsonObject payload = new JsonObject();
        JsonArray msgsArr = new JsonArray();

        if (room.getMessages() != null) {
            for (Message m : room.getMessages()) {
                JsonObject mObj = new JsonObject();
                mObj.addProperty("sender", m.getSender());
                mObj.addProperty("content", m.getContent());
                mObj.addProperty("room", m.getRoom());
                mObj.addProperty("timestamp", m.getTimestamp());
                msgsArr.add(mObj);
            }
        }
        payload.add("messages", msgsArr);
        resp.add("payload", payload);
        sendMessage(session, resp);
    }

    private void sendUserList(Session session) {
        JsonObject resp = new JsonObject();
        resp.addProperty("type", "USER_LIST");
        JsonObject payload = new JsonObject();
        JsonArray usersArr = new JsonArray();

        for (User u : storage.getUsers()) {
            JsonObject uObj = new JsonObject();
            uObj.addProperty("username", u.getUsername());
            uObj.addProperty("role", u.getRole());
            uObj.addProperty("blocked", u.isBlocked());
            usersArr.add(uObj);
        }
        payload.add("users", usersArr);
        resp.add("payload", payload);
        sendMessage(session, resp);
    }

    private void broadcastRoomList() {
        for (Session s : activeSessions.values()) {
            sendRoomList(s);
        }
    }

    private void broadcastOnlineUsers() {
        JsonObject resp = new JsonObject();
        resp.addProperty("type", "ONLINE_USERS");
        JsonObject payload = new JsonObject();
        JsonArray usersArr = new JsonArray();

        for (String u : activeSessions.keySet()) {
            // Find correct casing
            User dbUser = storage.getUser(u);
            usersArr.add(dbUser != null ? dbUser.getUsername() : u);
        }
        payload.add("users", usersArr);
        resp.add("payload", payload);

        for (Session s : activeSessions.values()) {
            sendMessage(s, resp);
        }
    }

    private void broadcastUserJoined(String roomName, String username) {
        JsonObject resp = new JsonObject();
        resp.addProperty("type", "USER_JOINED");
        JsonObject payload = new JsonObject();
        payload.addProperty("username", username);
        payload.addProperty("room", roomName);
        resp.add("payload", payload);

        broadcastToRoom(roomName, resp);
        broadcastRoomMembersToRoom(roomName);
    }

    private void broadcastUserLeft(String roomName, String username) {
        JsonObject resp = new JsonObject();
        resp.addProperty("type", "USER_LEFT");
        JsonObject payload = new JsonObject();
        payload.addProperty("username", username);
        payload.addProperty("room", roomName);
        resp.add("payload", payload);

        broadcastToRoom(roomName, resp);
        broadcastRoomMembersToRoom(roomName);
    }

    private void broadcastRoomMembersToRoom(String roomName) {
        Room room = storage.getRoom(roomName);
        if (room == null) return;

        JsonObject resp = new JsonObject();
        resp.addProperty("type", "ROOM_MEMBERS");
        JsonObject payload = new JsonObject();
        payload.addProperty("room", roomName);
        JsonArray members = new JsonArray();
        for (String m : room.getMembers()) {
            members.add(m);
        }
        payload.add("members", members);
        resp.add("payload", payload);

        broadcastToRoom(roomName, resp);
    }

    private void broadcastToRoom(String roomName, JsonObject messageJson) {
        for (Session s : activeSessions.values()) {
            String currentRoom = (String) s.getUserProperties().get("currentRoom");
            if (roomName.equals(currentRoom)) {
                sendMessage(s, messageJson);
            }
        }
    }

    private void broadcastUserListToAdmins() {
        for (Session s : activeSessions.values()) {
            if (isAdmin(s)) {
                sendUserList(s);
            }
        }
    }

    private void broadcastRoomListToAdmins() {
        // Admins receive ROOM_LIST naturally from standard broadcasts,
        // but if there are separate admin specific lists, we handle them.
    }

    private void sendError(Session session, String errorMsg) {
        JsonObject err = new JsonObject();
        err.addProperty("type", "ERROR");
        err.addProperty("error", errorMsg);
        sendMessage(session, err);
    }

    private void sendMessage(Session session, JsonObject json) {
        if (session != null && session.isOpen()) {
            try {
                session.getBasicRemote().sendText(gson.toJson(json));
            } catch (IOException e) {
                System.err.println("Error sending WS message to session " + session.getId() + ": " + e.getMessage());
            }
        }
    }

    public static void disconnectUser(String username) {
        Session targetSession = activeSessions.get(username.toLowerCase());
        if (targetSession != null && targetSession.isOpen()) {
            try {
                JsonObject err = new JsonObject();
                err.addProperty("type", "ERROR");
                err.addProperty("error", "Your account has been deleted by administrator");
                targetSession.getBasicRemote().sendText(new Gson().toJson(err));
                targetSession.close();
            } catch (IOException e) {
                // ignore
            }
            activeSessions.remove(username.toLowerCase());
        }
    }

    public static void broadcastUpdates() {
        Gson localGson = new Gson();
        JsonStorageManager localStorage = JsonStorageManager.getInstance();

        // 1. Send user list to admins
        JsonObject userListResp = new JsonObject();
        userListResp.addProperty("type", "USER_LIST");
        JsonObject userListPayload = new JsonObject();
        JsonArray usersArr = new JsonArray();
        for (User u : localStorage.getUsers()) {
            JsonObject uObj = new JsonObject();
            uObj.addProperty("username", u.getUsername());
            uObj.addProperty("role", u.getRole());
            uObj.addProperty("blocked", u.isBlocked());
            usersArr.add(uObj);
        }
        userListPayload.add("users", usersArr);
        userListResp.add("payload", userListPayload);
        String userListJson = localGson.toJson(userListResp);

        // 2. Online users list
        JsonObject onlineUsersResp = new JsonObject();
        onlineUsersResp.addProperty("type", "ONLINE_USERS");
        JsonObject onlineUsersPayload = new JsonObject();
        JsonArray onlineUsersArr = new JsonArray();
        for (String u : activeSessions.keySet()) {
            User dbUser = localStorage.getUser(u);
            onlineUsersArr.add(dbUser != null ? dbUser.getUsername() : u);
        }
        onlineUsersPayload.add("users", onlineUsersArr);
        onlineUsersResp.add("payload", onlineUsersPayload);
        String onlineUsersJson = localGson.toJson(onlineUsersResp);

        // 3. Room list
        JsonObject roomListResp = new JsonObject();
        roomListResp.addProperty("type", "ROOM_LIST");
        JsonObject roomListPayload = new JsonObject();
        JsonArray roomsArr = new JsonArray();
        for (Room r : localStorage.getRooms()) {
            JsonObject roomObj = new JsonObject();
            roomObj.addProperty("name", r.getName());
            roomObj.addProperty("memberCount", r.getMembers().size());
            roomsArr.add(roomObj);
        }
        roomListPayload.add("rooms", roomsArr);
        roomListResp.add("payload", roomListPayload);
        String roomListJson = localGson.toJson(roomListResp);

        // Broadcast to sessions
        for (Session s : activeSessions.values()) {
            if (s != null && s.isOpen()) {
                try {
                    s.getBasicRemote().sendText(onlineUsersJson);
                    s.getBasicRemote().sendText(roomListJson);

                    String role = (String) s.getUserProperties().get("role");
                    if ("ADMIN".equals(role)) {
                        s.getBasicRemote().sendText(userListJson);
                    }
                } catch (IOException e) {
                    System.err.println("Error sending broadcast updates: " + e.getMessage());
                }
            }
        }
    }
}
