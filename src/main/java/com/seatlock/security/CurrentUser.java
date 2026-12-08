package com.seatlock.security;

import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.jwt.Jwt;

/**
 * Pulls the authenticated user id out of the JWT subject.
 * <p>
 * The subject is the only identity source the API trusts: a user id in a request body is never
 * proof of anything.
 */
public final class CurrentUser {

    private CurrentUser() {
    }

    public static long id(Authentication authentication) {
        return id((Jwt) authentication.getPrincipal());
    }

    public static long id(Jwt jwt) {
        return Long.parseLong(jwt.getSubject());
    }
}
