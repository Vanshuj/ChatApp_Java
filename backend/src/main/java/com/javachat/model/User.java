package com.javachat.model;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class User {
    private String username;
    private String password;      // Plain text (for simplicity)
    private String role;          // "USER" or "ADMIN"
    private boolean blocked;
}
