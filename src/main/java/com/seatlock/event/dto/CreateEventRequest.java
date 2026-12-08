package com.seatlock.event.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Future;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.Instant;

/**
 * Admin payload for creating an event. Seats are not part of it: the service generates
 * rowCount x seatsPerRow of them.
 */
public record CreateEventRequest(
        @NotBlank @Size(max = 160) @Schema(example = "Midnight Jazz Quartet") String name,
        @NotBlank @Size(max = 200) @Schema(example = "Blue Note Hall") String venue,
        @NotNull @Future @Schema(example = "2027-03-14T19:30:00Z") Instant startsAt,
        @Min(1) @Max(100) @Schema(example = "10") int rows,
        @Min(1) @Max(100) @Schema(example = "12") int seatsPerRow,
        @NotNull @DecimalMin("0.00") @Digits(integer = 8, fraction = 2)
        @Schema(example = "49.50") BigDecimal price) {
}
