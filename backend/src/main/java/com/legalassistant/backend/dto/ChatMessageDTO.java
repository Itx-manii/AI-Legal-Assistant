package com.legalassistant.backend.dto;

import com.fasterxml.jackson.annotation.JsonFormat;
import java.time.OffsetDateTime;

public class ChatMessageDTO {
    private Long id;
    private String content;
    private String role;
    private String mode;

    @JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "yyyy-MM-dd'T'HH:mm:ss.SSSX", timezone = "UTC")
    private OffsetDateTime timestamp;

    private Boolean ragUsed;

    public ChatMessageDTO() {
    }

    public ChatMessageDTO(Long id, String content, String role, String mode, OffsetDateTime timestamp, Boolean ragUsed) {
        this.id = id;
        this.content = content;
        this.role = role;
        this.mode = mode;
        this.timestamp = timestamp;
        this.ragUsed = ragUsed;
    }

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getContent() {
        return content;
    }

    public void setContent(String content) {
        this.content = content;
    }

    public String getRole() {
        return role;
    }

    public void setRole(String role) {
        this.role = role;
    }

    public String getMode() {
        return mode;
    }

    public void setMode(String mode) {
        this.mode = mode;
    }

    public OffsetDateTime getTimestamp() {
        return timestamp;
    }

    public void setTimestamp(OffsetDateTime timestamp) {
        this.timestamp = timestamp;
    }

    public Boolean getRagUsed() {
        return ragUsed;
    }

    public void setRagUsed(Boolean ragUsed) {
        this.ragUsed = ragUsed;
    }
}
