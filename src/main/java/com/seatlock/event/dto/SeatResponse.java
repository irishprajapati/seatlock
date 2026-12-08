package com.seatlock.event.dto;

import com.seatlock.event.Seat;

/** A seat inside the seat map. The id is what a hold request will send. */
public record SeatResponse(Long id, int number, String status) {

    public static SeatResponse from(Seat seat) {
        return new SeatResponse(seat.getId(), seat.getSeatNumber(), seat.getStatus().name());
    }
}
