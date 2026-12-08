package com.seatlock.security;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Base64;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * JWT settings from the environment. {@code @Validated} makes a missing {@code JWT_SECRET} a
 * startup failure with a readable message instead of a broken first login.
 */
@ConfigurationProperties(prefix = "app.security.jwt")
@Validated
public record JwtProperties(
        @NotBlank String secret,
        @NotBlank String issuer,
        @NotNull Duration accessTokenTtl) {

    private static final int MIN_KEY_BYTES = 32;

    /**
     * The HMAC signing key. The secret is read as base64 when it decodes to at least 32 bytes,
     * otherwise as raw UTF-8 text - either way HS256 needs 256 bits of entropy.
     */
    public SecretKey signingKey() {
        byte[] keyBytes;
        try {
            keyBytes = Base64.getDecoder().decode(secret);
        } catch (IllegalArgumentException notBase64) {
            keyBytes = secret.getBytes(StandardCharsets.UTF_8);
        }
        if (keyBytes.length < MIN_KEY_BYTES) {
            throw new IllegalStateException(
                    "JWT_SECRET must provide at least 256 bits (32 bytes) for HS256. Generate one with: openssl rand -base64 48");
        }
        return new SecretKeySpec(keyBytes, "HmacSHA256");
    }
}
