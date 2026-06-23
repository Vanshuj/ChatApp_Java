package com.javachat.client.model;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

@JsonIgnoreProperties(ignoreUnknown = true)
public class ChatMessageEvent {
    public String type; // MESSAGE | USER_JOINED | USER_LEFT
    public Long id;
    public Long roomId;
    public String username;
    public String content;
    public String sentAt;
}
