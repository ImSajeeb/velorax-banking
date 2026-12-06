package com.velorax.security.dto;

import java.util.List;

public record AuthResponse(
        String accessToken,
        String tokenType,
        long expiresInMs,
        Long userId,
        String username,
        List<String> roles
) {
}
