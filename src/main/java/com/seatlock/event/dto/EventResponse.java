package com.seatlock.event.dto;

import com.seatlock.event.Event;
import java.math.BigDecimal;
import java.time.Instant;

public record EventResponse(
        Long id,
        String name,
        String venue,
        Instant startsAt,
        int rowCount,
        int seatsPerRow,
        int totalSeats,
        BigDecimal price,
        Instant createdAt) {

    public static EventResponse from(Event event) {
        return new EventResponse(
                event.getId(),
                event.getName(),
                event.getVenue(),
                event.getStartsAt(),
                event.getRowCount(),
                event.getSeatsPerRow(),
                event.totalSeats(),
                event.getPrice(),
                event.getCreatedAt());
    }
}
