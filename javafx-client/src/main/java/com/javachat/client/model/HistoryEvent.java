package com.javachat.client.model;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.util.List;

@JsonIgnoreProperties(ignoreUnknown = true)
public class HistoryEvent {
    public String type;
    public Long roomId;
    public List<ChatMessageEvent> messages;
}
