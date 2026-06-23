package com.javachat.client.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.javachat.client.SessionContext;
import com.javachat.client.model.AuthResponse;
import com.javachat.client.model.ChatMessageEvent;
import com.javachat.client.model.RoomInfo;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.List;
import java.util.Map;

/**
 * REST API client mirroring TRD 2.3 endpoints:
 * POST /api/auth/register, POST /api/auth/login,
 * GET /api/rooms, POST /api/rooms, GET /api/rooms/{id}/messages
 */
public class ApiService {

    private static final String BASE_URL = "http://localhost:8080/api";
    private final HttpClient httpClient = HttpClient.newHttpClient();
    private final ObjectMapper mapper = new ObjectMapper();

    public AuthResponse register(String username, String password) throws Exception {
        String body = mapper.writeValueAsString(Map.of("username", username, "password", password));
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(BASE_URL + "/auth/register"))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body))
                .build();

        HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
        return parseAuthOrThrow(response);
    }

    public AuthResponse login(String username, String password) throws Exception {
        String body = mapper.writeValueAsString(Map.of("username", username, "password", password));
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(BASE_URL + "/auth/login"))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body))
                .build();

        HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
        return parseAuthOrThrow(response);
    }

    public List<RoomInfo> getRooms() throws Exception {
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(BASE_URL + "/rooms"))
                .header("Authorization", "Bearer " + SessionContext.getInstance().getToken())
                .GET()
                .build();

        HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() >= 400) {
            throw new RuntimeException("Failed to load rooms (HTTP " + response.statusCode() + ")");
        }
        return mapper.readValue(response.body(), mapper.getTypeFactory().constructCollectionType(List.class, RoomInfo.class));
    }

    public RoomInfo createRoom(String name, String description) throws Exception {
        String body = mapper.writeValueAsString(Map.of("name", name, "description", description == null ? "" : description));
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(BASE_URL + "/rooms"))
                .header("Content-Type", "application/json")
                .header("Authorization", "Bearer " + SessionContext.getInstance().getToken())
                .POST(HttpRequest.BodyPublishers.ofString(body))
                .build();

        HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() >= 400) {
            Map<String, Object> err = mapper.readValue(response.body(), Map.class);
            throw new RuntimeException(String.valueOf(err.getOrDefault("message", "Failed to create room")));
        }
        return mapper.readValue(response.body(), RoomInfo.class);
    }

    public List<ChatMessageEvent> getRoomMessages(Long roomId) throws Exception {
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(BASE_URL + "/rooms/" + roomId + "/messages"))
                .header("Authorization", "Bearer " + SessionContext.getInstance().getToken())
                .GET()
                .build();

        HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() >= 400) {
            throw new RuntimeException("Failed to load message history");
        }
        // Backend returns raw Message entities; map relevant fields manually for resilience
        List<Map<String, Object>> raw = mapper.readValue(response.body(), List.class);
        return raw.stream().map(m -> {
            ChatMessageEvent e = new ChatMessageEvent();
            e.type = "CHAT".equals(m.get("messageType")) ? "MESSAGE" : String.valueOf(m.get("messageType"));
            e.username = (String) m.get("username");
            e.content = (String) m.get("content");
            e.sentAt = (String) m.get("sentAt");
            return e;
        }).toList();
    }

    private AuthResponse parseAuthOrThrow(HttpResponse<String> response) throws Exception {
        if (response.statusCode() >= 400) {
            Map<String, Object> err = mapper.readValue(response.body(), Map.class);
            throw new RuntimeException(String.valueOf(err.getOrDefault("message", "Request failed")));
        }
        return mapper.readValue(response.body(), AuthResponse.class);
    }
}
