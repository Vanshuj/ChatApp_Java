package com.javachat.model;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class Message {
    private String sender;
    private String content;
    private String room;
    private String timestamp;     // ISO format: "2026-06-20T12:30:00"
}
