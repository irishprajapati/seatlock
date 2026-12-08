package com.seatlock.booking;

import com.seatlock.event.Seat;
import com.seatlock.event.SeatRepository;
import com.seatlock.event.SeatStatus;
import java.time.Instant;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Expires one hold. Separate from the scheduler so each hold gets its own transaction: one failing
 * booking cannot roll back the others, and the scheduled thread never holds a long-lived transaction.
 * <p>
 * It competes with confirm and cancel for the same booking row and seat rows, and resolves it the
 * safe way: lock the booking, re-check it is still an expired hold, lock the seats, then release
 * only the seats this booking still owns.
 */
@Service
public class HoldExpiryService {

    private static final Logger log = LoggerFactory.getLogger(HoldExpiryService.class);

    private final BookingRepository bookings;
    private final BookingSeatRepository bookingSeats;
    private final SeatRepository seats;

    public HoldExpiryService(BookingRepository bookings, BookingSeatRepository bookingSeats, SeatRepository seats) {
        this.bookings = bookings;
        this.bookingSeats = bookingSeats;
        this.seats = seats;
    }

    @Transactional
    public boolean expire(long bookingId) {
        Booking booking = bookings.findByIdForUpdate(bookingId).orElse(null);
        if (booking == null || booking.getStatus() != BookingStatus.HELD) {
            return false; // confirmed, cancelled or already expired meanwhile
        }
        Instant now = Instant.now();
        if (booking.getExpiresAt().isAfter(now)) {
            return false; // confirmed/cancel would have changed status; this is just belt and braces
        }

        List<Long> candidates = bookingSeats.findActiveSeatIds(bookingId).stream().sorted().toList();
        List<Seat> locked = candidates.isEmpty() ? List.of() : seats.lockByIds(candidates);
        // Ownership is re-read while the seat locks are held, so a seat reclaimed by a new hold in
        // the meantime is not freed by this sweep.
        List<Long> stillOwned = bookingSeats.findActiveSeatIds(bookingId);

        bookingSeats.deactivateByBookingId(bookingId);
        for (Seat seat : locked) {
            if (stillOwned.contains(seat.getId()) && seat.getStatus() == SeatStatus.HELD) {
                seat.markAvailable();
            }
        }
        booking.expire();
        log.debug("Expired hold {} and released {} seat(s)", bookingId, stillOwned.size());
        return true;
    }
}
