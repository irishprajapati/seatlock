package com.seatlock.booking.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;
import java.util.List;

/** Seat ids to hold. The upper bound comes from configuration, so it is checked in the service. */
public record HoldSeatsRequest(
        @NotEmpty @Size(max = 20)
        @Schema(description = "Seat ids, all from the event in the path", example = "[1, 2, 3]")
        List<Long> seatIds) {
}
