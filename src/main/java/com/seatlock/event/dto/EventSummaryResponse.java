package com.seatlock.event.dto;

import com.seatlock.event.Event;
import java.math.BigDecimal;
import java.time.Instant;

/** Slim shape for the paginated public listing. */
public record EventSummaryResponse(
        Long id,
        String name,
        String venue,
        Instant startsAt,
        BigDecimal price,
        int totalSeats) {

    public static EventSummaryResponse from(Event event) {
        return new EventSummaryResponse(
                event.getId(),
                event.getName(),
                event.getVenue(),
                event.getStartsAt(),
                event.getPrice(),
                event.totalSeats());
    }
}
