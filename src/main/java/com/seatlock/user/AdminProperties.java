package com.seatlock.user;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Initial admin credentials, bound from {@code ADMIN_EMAIL} / {@code ADMIN_PASSWORD}.
 * No defaults: an unset admin is simply not created.
 */
@ConfigurationProperties(prefix = "app.bootstrap.admin")
public record AdminProperties(String email, String password) {

    public boolean isConfigured() {
        return email != null && !email.isBlank() && password != null && !password.isBlank();
    }
}
