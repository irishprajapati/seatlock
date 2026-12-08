package com.seatlock.event;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/**
 * One physical seat of one event. {@code status} is the availability projection the hold
 * transaction mutates under a row lock; the booking history lives in {@code booking_seats}.
 */
@Entity
@Table(name = "seats")
public class Seat {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "event_id", nullable = false)
    private Event event;

    @Column(name = "seat_row", nullable = false)
    private int seatRow;

    @Column(name = "seat_number", nullable = false)
    private int seatNumber;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private SeatStatus status;

    protected Seat() {
        // required by JPA
    }

    public Seat(Event event, int seatRow, int seatNumber) {
        this.event = event;
        this.seatRow = seatRow;
        this.seatNumber = seatNumber;
        this.status = SeatStatus.AVAILABLE;
    }

    /** Used by the hold/cancel flows; the state machine itself is enforced in the service layer. */
    public void markHeld() {
        this.status = SeatStatus.HELD;
    }

    public void markBooked() {
        this.status = SeatStatus.BOOKED;
    }

    public void markAvailable() {
        this.status = SeatStatus.AVAILABLE;
    }

    public Long getId() {
        return id;
    }

    public Event getEvent() {
        return event;
    }

    public int getSeatRow() {
        return seatRow;
    }

    public int getSeatNumber() {
        return seatNumber;
    }

    public SeatStatus getStatus() {
        return status;
    }
}
