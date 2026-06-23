package com.javachat.repository;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.javachat.model.Message;
import com.javachat.model.Room;
import com.javachat.model.User;

import java.io.File;
import java.io.FileReader;
import java.io.FileWriter;
import java.io.IOException;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

public class JsonStorageManager {
    private static JsonStorageManager instance;
    private final File dbFile;
    private final Gson gson;
    private ChatDatabase database;

    private static class ChatDatabase {
        private Map<String, User> users = new ConcurrentHashMap<>();
        private Map<String, Room> rooms = new ConcurrentHashMap<>();

        public Map<String, User> getUsers() { return users; }
        public void setUsers(Map<String, User> users) { this.users = users; }
        public Map<String, Room> getRooms() { return rooms; }
        public void setRooms(Map<String, Room> rooms) { this.rooms = rooms; }
    }

    private JsonStorageManager() {
        this.gson = new GsonBuilder().setPrettyPrinting().create();
        this.dbFile = resolveDatabaseFile();
        loadDatabase();
    }

    public static synchronized JsonStorageManager getInstance() {
        if (instance == null) {
            instance = new JsonStorageManager();
        }
        return instance;
    }

    private File resolveDatabaseFile() {
        File file = new File("chatdb.json");
        File parentDir = new File("..");
        File backendInParent = new File(parentDir, "backend");
        if (backendInParent.exists() && backendInParent.isDirectory()) {
            file = new File(parentDir, "chatdb.json");
        }
        return file;
    }

    private synchronized void loadDatabase() {
        if (!dbFile.exists()) {
            seedDefaultData();
            return;
        }
        try (FileReader reader = new FileReader(dbFile)) {
            database = gson.fromJson(reader, ChatDatabase.class);
            if (database == null) {
                database = new ChatDatabase();
            }
            if (database.getUsers() == null) {
                database.setUsers(new ConcurrentHashMap<>());
            }
            if (database.getRooms() == null) {
                database.setRooms(new ConcurrentHashMap<>());
            }
        } catch (IOException e) {
            System.err.println("Error reading database file: " + e.getMessage());
            seedDefaultData();
        }
    }

    public synchronized void saveDatabase() {
        try (FileWriter writer = new FileWriter(dbFile)) {
            gson.toJson(database, writer);
        } catch (IOException e) {
            System.err.println("Error writing database file: " + e.getMessage());
        }
    }

    private void seedDefaultData() {
        database = new ChatDatabase();
        
        // Seed users
        User admin = new User("admin", "admin123", "ADMIN", false);
        User john = new User("john", "pass123", "USER", false);
        database.getUsers().put(admin.getUsername().toLowerCase(), admin);
        database.getUsers().put(john.getUsername().toLowerCase(), john);

        // Seed rooms
        Room general = new Room("General", new HashSet<>(Arrays.asList("admin", "john")), new ArrayList<>());
        general.getMessages().add(new Message("admin", "Welcome to General!", "General", "2026-06-20T12:30:00"));
        
        Room techTalk = new Room("Tech-Talk", new HashSet<>(Collections.singletonList("admin")), new ArrayList<>());
        Room random = new Room("Random", new HashSet<>(), new ArrayList<>());

        database.getRooms().put(general.getName(), general);
        database.getRooms().put(techTalk.getName(), techTalk);
        database.getRooms().put(random.getName(), random);

        saveDatabase();
    }

    public synchronized User getUser(String username) {
        if (username == null) return null;
        return database.getUsers().get(username.toLowerCase());
    }

    public synchronized void addUser(User user) {
        if (user == null || user.getUsername() == null) return;
        database.getUsers().put(user.getUsername().toLowerCase(), user);
        saveDatabase();
    }

    public synchronized void updateUser(User user) {
        if (user == null || user.getUsername() == null) return;
        database.getUsers().put(user.getUsername().toLowerCase(), user);
        saveDatabase();
    }

    public synchronized void deleteUser(String username) {
        if (username == null) return;
        database.getUsers().remove(username.toLowerCase());
        // Clean up user from rooms
        for (Room room : database.getRooms().values()) {
            room.getMembers().remove(username);
        }
        saveDatabase();
    }

    public synchronized Collection<User> getUsers() {
        return new ArrayList<>(database.getUsers().values());
    }

    public synchronized Collection<Room> getRooms() {
        return new ArrayList<>(database.getRooms().values());
    }

    public synchronized Room getRoom(String name) {
        if (name == null) return null;
        return database.getRooms().get(name);
    }

    public synchronized void addRoom(Room room) {
        if (room == null || room.getName() == null) return;
        database.getRooms().put(room.getName(), room);
        saveDatabase();
    }

    public synchronized void deleteRoom(String name) {
        if (name == null) return;
        database.getRooms().remove(name);
        saveDatabase();
    }

    public synchronized void addMessage(String roomName, Message message) {
        Room room = getRoom(roomName);
        if (room != null && message != null) {
            if (room.getMessages() == null) {
                room.setMessages(new ArrayList<>());
            }
            room.getMessages().add(message);
            // Cap at 50 messages
            while (room.getMessages().size() > 50) {
                room.getMessages().remove(0);
            }
            saveDatabase();
        }
    }
}
