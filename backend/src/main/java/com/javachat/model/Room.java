package com.javachat.model;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import java.util.List;
import java.util.Set;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class Room {
    private String name;
    private Set<String> members;
    private List<Message> messages;   // Keep only last 50 messages
}
