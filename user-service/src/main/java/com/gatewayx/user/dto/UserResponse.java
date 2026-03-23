package com.gatewayx.user.dto;

import com.gatewayx.user.entity.AppUser;

import java.time.Instant;

public record UserResponse(
        Long id,
        String email,
        String name,
        String role,
        Instant createdAt
) {
    public static UserResponse from(AppUser user) {
        return new UserResponse(
                user.getId(),
                user.getEmail(),
                user.getName(),
                user.getRole().name(),
                user.getCreatedAt()
        );
    }
}
