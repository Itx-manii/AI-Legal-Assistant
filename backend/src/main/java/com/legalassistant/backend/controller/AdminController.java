package com.legalassistant.backend.controller;

import com.legalassistant.backend.dto.MessageResponse;
import com.legalassistant.backend.dto.RoleUpdateRequest;
import com.legalassistant.backend.dto.UserResponseDTO;
import com.legalassistant.backend.entity.User;
import com.legalassistant.backend.repository.UserRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import com.legalassistant.backend.security.services.UserDetailsImpl;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/api/admin")
@PreAuthorize("hasRole('ADMIN')")
public class AdminController {
    private static final String SUPER_ADMIN_EMAIL = "naumantariq805@gmail.com";

    @Autowired
    private UserRepository userRepository;

    @GetMapping("/users")
    public ResponseEntity<List<UserResponseDTO>> getAllUsers() {
        List<User> users = userRepository.findAll();
        List<UserResponseDTO> userDTOs = users.stream()
                .map(UserResponseDTO::new)
                .collect(Collectors.toList());
        return ResponseEntity.ok(userDTOs);
    }

    @PutMapping("/users/{id}/role")
    public ResponseEntity<?> updateUserRole(@PathVariable Long id, @RequestBody RoleUpdateRequest request,
                                            @AuthenticationPrincipal UserDetailsImpl currentUser) {
        if (!SUPER_ADMIN_EMAIL.equalsIgnoreCase(currentUser.getEmail())) {
            return ResponseEntity.status(403).body(new MessageResponse("Error: Only the Super Admin can modify user roles."));
        }

        User user = userRepository.findById(id).orElse(null);
        if (user == null) {
            return ResponseEntity.badRequest().body(new MessageResponse("Error: User not found."));
        }

        if (SUPER_ADMIN_EMAIL.equalsIgnoreCase(user.getEmail())) {
            return ResponseEntity.badRequest().body(new MessageResponse("Error: Base Super Admin status cannot be revoked."));
        }

        String newRole = request.getRole();
        if ("ROLE_ADMIN".equals(newRole) || "ROLE_USER".equals(newRole)) {
            user.setRole(newRole);
            userRepository.save(user);
            return ResponseEntity.ok(new MessageResponse("User role updated successfully!"));
        } else {
            return ResponseEntity.badRequest().body(new MessageResponse("Error: Invalid role."));
        }
    }

    @PutMapping("/users/{id}/block")
    public ResponseEntity<?> toggleUserBlock(@PathVariable Long id, @RequestParam boolean blocked, 
                                             @AuthenticationPrincipal UserDetailsImpl currentUser) {
        if (!SUPER_ADMIN_EMAIL.equalsIgnoreCase(currentUser.getEmail())) {
            return ResponseEntity.status(403).body(new MessageResponse("Error: Only the Super Admin can block users."));
        }

        User targetUser = userRepository.findById(id)
                .orElseThrow(() -> new RuntimeException("Error: User not found."));

        if (SUPER_ADMIN_EMAIL.equalsIgnoreCase(targetUser.getEmail())) {
            return ResponseEntity.badRequest().body(new MessageResponse("Error: Base Super Admin cannot be blocked."));
        }
        
        if (currentUser.getId().equals(id)) {
            return ResponseEntity.badRequest().body(new MessageResponse("Error: You cannot block yourself."));
        }

        User user = userRepository.findById(id).orElse(null);
        if (user == null) {
            return ResponseEntity.badRequest().body(new MessageResponse("Error: User not found."));
        }

        user.setBlocked(blocked);
        userRepository.save(user);
        
        String status = blocked ? "blocked" : "unblocked";
        return ResponseEntity.ok(new MessageResponse("User " + status + " successfully!"));
    }

    @DeleteMapping("/users/{id}")
    public ResponseEntity<?> deleteUser(@PathVariable Long id, @AuthenticationPrincipal UserDetailsImpl currentUser) {
        if (!SUPER_ADMIN_EMAIL.equalsIgnoreCase(currentUser.getEmail())) {
            return ResponseEntity.status(403).body(new MessageResponse("Error: Only the Super Admin can delete users."));
        }

        User targetUser = userRepository.findById(id)
                .orElseThrow(() -> new RuntimeException("Error: User not found."));

        if (SUPER_ADMIN_EMAIL.equalsIgnoreCase(targetUser.getEmail())) {
            return ResponseEntity.badRequest().body(new MessageResponse("Error: Base Super Admin cannot be deleted."));
        }
        
        if (currentUser.getId().equals(id)) {
            return ResponseEntity.badRequest().body(new MessageResponse("Error: You cannot delete yourself."));
        }

        if (!userRepository.existsById(id)) {
            return ResponseEntity.badRequest().body(new MessageResponse("Error: User not found."));
        }

        userRepository.deleteById(id);
        return ResponseEntity.ok(new MessageResponse("User and all associated data deleted successfully!"));
    }
}
