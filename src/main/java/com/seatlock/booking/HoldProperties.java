package com.seatlock.booking;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * Hold rules from the environment: how long a hold lives and how many seats one request may take.
 */
@ConfigurationProperties(prefix = "app.hold")
@Validated
public record HoldProperties(
        @NotNull Duration ttl,
        @Min(1) @Max(20) int maxSeatsPerHold,
        @NotNull Duration expirySweepInterval,
        boolean sweeperEnabled) {
}
