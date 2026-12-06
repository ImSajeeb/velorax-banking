package com.velorax.security;

import com.velorax.common.exception.UnauthorizedAccessException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

/**
 * Helper methods for inspecting the authenticated principal and enforcing ownership checks.
 */
public final class SecurityUtils {

    private SecurityUtils() {
    }

    public static CustomUserDetails currentUser() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !(auth.getPrincipal() instanceof CustomUserDetails principal)) {
            throw new UnauthorizedAccessException("No authenticated user in security context");
        }
        return principal;
    }

    public static Long currentUserId() {
        return currentUser().getUserId();
    }

    public static boolean isAdmin() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null) {
            return false;
        }
        return auth.getAuthorities().stream()
                .anyMatch(a -> "ROLE_ADMIN".equals(a.getAuthority()));
    }

    public static void assertAdminOrOwner(Long ownerUserId) {
        if (isAdmin()) {
            return;
        }
        assertOwner(ownerUserId, "You are not authorized to access this resource");
    }

    public static void assertOwner(Long ownerUserId, String message) {
        Long currentUserId = currentUserId();
        if (ownerUserId == null || !ownerUserId.equals(currentUserId)) {
            throw new UnauthorizedAccessException(message);
        }
    }
}
