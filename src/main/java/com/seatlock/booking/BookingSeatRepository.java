package com.seatlock.booking;

import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface BookingSeatRepository extends JpaRepository<BookingSeat, BookingSeatId> {

    /** Seats this booking currently owns. Ownership is the {@code active} flag, not seat status. */
    @Query("select bs.seat.id from BookingSeat bs where bs.id.bookingId = :bookingId and bs.active = true")
    List<Long> findActiveSeatIds(@Param("bookingId") Long bookingId);

    /** Every seat the booking was ever for, active or not - used for responses. */
    @Query("""
           select bs from BookingSeat bs
           where bs.id.bookingId in :bookingIds
           order by bs.seat.seatRow, bs.seat.seatNumber
           """)
    List<BookingSeat> findAllByBookingIds(@Param("bookingIds") Collection<Long> bookingIds);

    /**
     * Flips ownership off. Only rows that are still active are touched, so a booking that already
     * lost a seat to a newer holder cannot take it back.
     */
    @Modifying
    @Query("update BookingSeat bs set bs.active = false where bs.id.bookingId = :bookingId and bs.active = true")
    int deactivateByBookingId(@Param("bookingId") Long bookingId);

    /**
     * Used when a stale hold is reclaimed: the old rows must stop being active before the new
     * booking can insert its own (the partial unique index enforces exactly one active row per seat).
     */
    @Modifying
    @Query("update BookingSeat bs set bs.active = false where bs.seat.id in :seatIds and bs.active = true")
    int deactivateBySeatIds(@Param("seatIds") Collection<Long> seatIds);

    /** Live (active, HELD, not expired by the caller's clock) holds for the given seats. */
    @Query("""
           select bs.seat.id as seatId, b.expiresAt as expiresAt
           from BookingSeat bs join bs.booking b
           where bs.active = true and b.status = :status and bs.seat.id in :seatIds
           """)
    List<ActiveHold> findActiveHolds(@Param("status") BookingStatus status,
                                     @Param("seatIds") Collection<Long> seatIds);
}
