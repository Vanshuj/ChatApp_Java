package com.javachat.client.model;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.time.LocalDateTime;
import java.util.List;

@JsonIgnoreProperties(ignoreUnknown = true)
public class AuthResponse {
    public String token;
    public Long userId;
    public String username;
    public String message;
}
