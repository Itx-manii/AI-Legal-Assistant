package com.legalassistant.backend.dto;

import com.legalassistant.backend.entity.User;

public class UserResponseDTO {
    private Long id;
    private String username;
    private String email;
    private String picture;
    private String role;
    private Boolean blocked;

    public UserResponseDTO() {
    }

    public UserResponseDTO(User user) {
        this.id = user.getId();
        this.username = user.getUsername();
        this.email = user.getEmail();
        this.picture = user.getPicture();
        this.role = user.getRole();
        this.blocked = user.isBlocked();
    }

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getUsername() {
        return username;
    }

    public void setUsername(String username) {
        this.username = username;
    }

    public String getEmail() {
        return email;
    }

    public void setEmail(String email) {
        this.email = email;
    }

    public String getPicture() {
        return picture;
    }

    public void setPicture(String picture) {
        this.picture = picture;
    }

    public String getRole() {
        return role;
    }

    public void setRole(String role) {
        this.role = role;
    }

    public Boolean getBlocked() {
        return blocked != null && blocked;
    }

    public void setBlocked(Boolean blocked) {
        this.blocked = blocked;
    }
}
