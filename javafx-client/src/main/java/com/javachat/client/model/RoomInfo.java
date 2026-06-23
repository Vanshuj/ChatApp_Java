package com.javachat.client.model;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

@JsonIgnoreProperties(ignoreUnknown = true)
public class RoomInfo {
    public Long id;
    public String name;
    public String description;
    public String createdBy;
    public String createdAt;
    public long memberCount;
    public long onlineCount;
}
