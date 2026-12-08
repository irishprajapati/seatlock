package com.seatlock.booking;

import com.seatlock.event.Seat;
import jakarta.persistence.Column;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.MapsId;
import jakarta.persistence.Table;

/**
 * Links a booking to a seat, and records <em>ownership</em>: {@code active} is true while this
 * booking is the current holder of the seat.
 * <p>
 * Rows survive cancellation so the booking keeps its history, but cancel/expire set
 * {@code active = false}. The partial unique index {@code ux_booking_seats_one_active_per_seat}
 * then makes "one live holder per seat" a database guarantee, not only a code convention.
 */
@Entity
@Table(name = "booking_seats")
public class BookingSeat {

    @EmbeddedId
    private BookingSeatId id;

    @MapsId("bookingId")
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "booking_id", nullable = false)
    private Booking booking;

    @MapsId("seatId")
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "seat_id", nullable = false)
    private Seat seat;

    @Column(nullable = false)
    private boolean active;

    protected BookingSeat() {
        // required by JPA
    }

    public BookingSeat(Booking booking, Seat seat) {
        this.id = new BookingSeatId(booking.getId(), seat.getId());
        this.booking = booking;
        this.seat = seat;
        this.active = true;
    }

    public BookingSeatId getId() {
        return id;
    }

    public Booking getBooking() {
        return booking;
    }

    public Seat getSeat() {
        return seat;
    }

    public boolean isActive() {
        return active;
    }

    public void deactivate() {
        this.active = false;
    }
}
