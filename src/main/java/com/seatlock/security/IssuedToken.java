package com.seatlock.security;

import java.time.Instant;

/**
 * A signed token plus the metadata the API returns to the client.
 */
public record IssuedToken(String value, long expiresInSeconds, Instant expiresAt) {
}
