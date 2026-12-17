package com.mistakemap.auth;

public record StudentResponse(
        Long id,
        String username,
        String displayName,
        String role
) {

    public static StudentResponse from(AppUser user) {
        return new StudentResponse(
                user.getId(),
                user.getUsername(),
                user.getDisplayName(),
                user.getRole().name()
        );
    }
}
