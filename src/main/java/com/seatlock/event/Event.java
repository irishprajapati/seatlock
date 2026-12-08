package com.seatlock.event;

import com.seatlock.user.User;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;

/**
 * An event owns a rectangular grid of seats (row_count x seats_per_row).
 */
@Entity
@Table(name = "events")
public class Event {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 160)
    private String name;

    @Column(nullable = false, length = 200)
    private String venue;

    @Column(name = "starts_at", nullable = false)
    private Instant startsAt;

    @Column(name = "row_count", nullable = false)
    private int rowCount;

    @Column(name = "seats_per_row", nullable = false)
    private int seatsPerRow;

    @Column(nullable = false, precision = 10, scale = 2)
    private BigDecimal price;

    /** Who created it. LAZY: loading an event never loads the admin row unless you ask for it. */
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "created_by", nullable = false)
    private User createdBy;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected Event() {
        // required by JPA
    }

    public Event(String name, String venue, Instant startsAt, int rowCount, int seatsPerRow,
                 BigDecimal price, User createdBy) {
        this.name = name;
        this.venue = venue;
        this.startsAt = startsAt;
        this.rowCount = rowCount;
        this.seatsPerRow = seatsPerRow;
        this.price = price;
        this.createdBy = createdBy;
        this.createdAt = Instant.now();
    }

    public int totalSeats() {
        return rowCount * seatsPerRow;
    }

    public Long getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public String getVenue() {
        return venue;
    }

    public Instant getStartsAt() {
        return startsAt;
    }

    public int getRowCount() {
        return rowCount;
    }

    public int getSeatsPerRow() {
        return seatsPerRow;
    }

    public BigDecimal getPrice() {
        return price;
    }

    public User getCreatedBy() {
        return createdBy;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
