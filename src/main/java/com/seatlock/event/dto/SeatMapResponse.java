package com.seatlock.event.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

/**
 * Public seat availability for one event: counts for a summary line plus the grid itself.
 */
public record SeatMapResponse(
        Long eventId,
        String name,
        String venue,
        Instant startsAt,
        BigDecimal price,
        int totalSeats,
        int availableSeats,
        int heldSeats,
        int bookedSeats,
        List<SeatRowResponse> rows) {
}
