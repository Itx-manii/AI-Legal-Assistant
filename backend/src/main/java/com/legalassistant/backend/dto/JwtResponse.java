package com.legalassistant.backend.dto;

public class JwtResponse {
    private String token;
    private Long id;
    private String username;
    private String email;
    private String picture;
    private String role;

    public JwtResponse() {
    }

    public JwtResponse(String token, Long id, String username, String email, String picture, String role) {
        this.token = token;
        this.id = id;
        this.username = username;
        this.email = email;
        this.picture = picture;
        this.role = role;
    }

    public String getToken() {
        return token;
    }

    public void setToken(String token) {
        this.token = token;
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
}
