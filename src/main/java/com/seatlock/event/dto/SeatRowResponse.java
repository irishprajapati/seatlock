package com.seatlock.event.dto;

import java.util.List;

/** One row of the seat map, ordered left to right. */
public record SeatRowResponse(int row, List<SeatResponse> seats) {
}
