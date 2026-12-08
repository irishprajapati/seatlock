package com.seatlock.booking;

import java.time.Instant;

/**
 * Read projection used while deciding whether a HELD seat is really still held:
 * an active booking_seats row pointing at a HELD booking that has not expired.
 */
public interface ActiveHold {

    Long getSeatId();

    Instant getExpiresAt();
}
