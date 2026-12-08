package com.seatlock.security;

/**
 * A signed token plus the metadata the API returns to the client.
 */
public record IssuedToken(String value, long expiresInSeconds) {
}
