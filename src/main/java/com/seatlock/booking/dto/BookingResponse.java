package com.seatlock.booking.dto;

import com.seatlock.booking.Booking;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

public record BookingResponse(
        Long id,
        Long eventId,
        String eventName,
        String status,
        int seatCount,
        BigDecimal totalAmount,
        List<Long> seatIds,
        Instant createdAt,
        Instant expiresAt,
        Instant confirmedAt,
        Instant cancelledAt) {

    public static BookingResponse from(Booking booking, List<Long> seatIds) {
        return new BookingResponse(
                booking.getId(),
                booking.getEvent().getId(),
                booking.getEvent().getName(),
                booking.getStatus().name(),
                seatIds.size(),
                booking.getTotalAmount(),
                seatIds,
                booking.getCreatedAt(),
                booking.getExpiresAt(),
                booking.getConfirmedAt(),
                booking.getCancelledAt());
    }
}
