package com.seatlock.booking;

import jakarta.persistence.Embeddable;
import java.io.Serializable;
import java.util.Objects;

/**
 * Composite key of {@code booking_seats} (booking_id, seat_id). Column names come from the
 * {@code @JoinColumn}s on {@link BookingSeat} via {@code @MapsId}, so they are not repeated here.
 */
@Embeddable
public class BookingSeatId implements Serializable {

    private Long bookingId;

    private Long seatId;

    protected BookingSeatId() {
        // required by JPA
    }

    public BookingSeatId(Long bookingId, Long seatId) {
        this.bookingId = bookingId;
        this.seatId = seatId;
    }

    public Long getBookingId() {
        return bookingId;
    }

    public Long getSeatId() {
        return seatId;
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) {
            return true;
        }
        if (!(other instanceof BookingSeatId that)) {
            return false;
        }
        return Objects.equals(bookingId, that.bookingId) && Objects.equals(seatId, that.seatId);
    }

    @Override
    public int hashCode() {
        return Objects.hash(bookingId, seatId);
    }
}
