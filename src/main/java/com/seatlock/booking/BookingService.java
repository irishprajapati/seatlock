package com.seatlock.booking;

import com.seatlock.booking.dto.BookingResponse;
import com.seatlock.booking.dto.HoldSeatsRequest;
import com.seatlock.common.ApiException;
import com.seatlock.common.PageResponse;
import com.seatlock.event.Event;
import com.seatlock.event.Seat;
import com.seatlock.event.SeatRepository;
import com.seatlock.event.SeatStatus;
import com.seatlock.user.User;
import com.seatlock.user.UserRepository;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Seat holds, confirmation and cancellation.
 * <p>
 * Every write follows the same lock order so concurrent transactions cannot deadlock:
 * <ol>
 *   <li>the booking row (only for confirm/cancel/sweeper - never for a new hold),</li>
 *   <li>the seat rows, always ascending by id,</li>
 *   <li>the booking_seats rows.</li>
 * </ol>
 * A new hold starts at step 2 and never waits on a booking row, so it cannot close a lock cycle.
 */
@Service
public class BookingService {

    private static final Logger log = LoggerFactory.getLogger(BookingService.class);

    private final BookingRepository bookings;
    private final BookingSeatRepository bookingSeats;
    private final SeatRepository seats;
    private final UserRepository users;
    private final HoldProperties holdProperties;

    public BookingService(BookingRepository bookings,
                          BookingSeatRepository bookingSeats,
                          SeatRepository seats,
                          UserRepository users,
                          HoldProperties holdProperties) {
        this.bookings = bookings;
        this.bookingSeats = bookingSeats;
        this.seats = seats;
        this.users = users;
        this.holdProperties = holdProperties;
    }

    /**
     * Holds 1..N seats for one user, all or nothing, in a single transaction.
     * <p>
     * The seat rows are selected {@code FOR UPDATE} in id order, so two requests touching the same
     * seats queue up instead of interleaving: the loser sees status {@code HELD} on a live hold and
     * gets a 409 without side effects.
     */
    @Transactional
    public BookingResponse hold(long eventId, HoldSeatsRequest request, long userId) {
        List<Long> requested = request.seatIds();
        if (new LinkedHashSet<>(requested).size() != requested.size()) {
            throw ApiException.badRequest("Seat ids must not repeat.");
        }
        if (requested.size() > holdProperties.maxSeatsPerHold()) {
            throw ApiException.badRequest(
                    "A hold can contain at most " + holdProperties.maxSeatsPerHold() + " seats.");
        }
        List<Long> orderedSeatIds = requested.stream().sorted().toList();

        // Lock order step 2: seats, ascending by id, within this event only.
        List<Seat> locked = seats.lockByIdsForEvent(eventId, orderedSeatIds);
        if (locked.size() != orderedSeatIds.size()) {
            throw ApiException.notFound("One or more seats do not belong to event " + eventId + ".");
        }

        Instant now = Instant.now();
        List<Long> unavailable = new ArrayList<>();
        List<Long> stale = new ArrayList<>();
        Map<Long, Instant> liveHolds = activeHoldsBySeatId(locked);
        for (Seat seat : locked) {
            switch (seat.getStatus()) {
                case BOOKED -> unavailable.add(seat.getId());
                case HELD -> {
                    Instant expiry = liveHolds.get(seat.getId());
                    if (expiry != null && expiry.isAfter(now)) {
                        unavailable.add(seat.getId());
                    } else {
                        stale.add(seat.getId());
                    }
                }
                case AVAILABLE -> {
                    // free
                }
            }
        }
        if (!unavailable.isEmpty()) {
            throw ApiException.conflict("These seats are not available: " + unavailable + ".");
        }

        if (!stale.isEmpty()) {
            // A hold expired but the sweeper has not run yet. Ownership is transferred here, under
            // the seat locks, so the sweeper will later skip these seats instead of freeing them.
            int released = bookingSeats.deactivateBySeatIds(stale);
            log.debug("Reclaimed {} seat(s) from expired holds: {}", released, stale);
        }

        User user = users.findById(userId)
                .orElseThrow(() -> ApiException.unauthorized("The authenticated account no longer exists."));
        Event event = locked.get(0).getEvent();
        BigDecimal total = event.getPrice().multiply(BigDecimal.valueOf(locked.size()));
        Booking booking = new Booking(user, event, total, now, now.plus(holdProperties.ttl()));
        bookings.save(booking);

        locked.forEach(Seat::markHeld);

        List<BookingSeat> links = locked.stream().map(seat -> new BookingSeat(booking, seat)).toList();
        bookingSeats.saveAll(links);

        return BookingResponse.from(booking, seatIdsOf(locked));
    }

    /**
     * Turns a live hold into a booking.
     * <p>
     * Confirming twice returns the same booking. An expired hold is rejected here even if the
     * sweeper has not touched it yet: the deadline is re-checked on the locked row.
     */
    @Transactional
    public BookingResponse confirm(long bookingId, long userId) {
        Booking booking = bookings.findByIdAndUserIdForUpdate(bookingId, userId)
                .orElseThrow(() -> ApiException.notFound("Booking " + bookingId + " was not found."));

        if (booking.getStatus() == BookingStatus.CONFIRMED) {
            return toResponse(booking);
        }
        if (booking.getStatus() != BookingStatus.HELD) {
            throw ApiException.conflict("Booking is " + booking.getStatus() + " and cannot be confirmed.");
        }
        Instant now = Instant.now();
        if (!booking.getExpiresAt().isAfter(now)) {
            throw ApiException.conflict("This hold expired at " + booking.getExpiresAt() + " and cannot be confirmed.");
        }

        List<Long> seatIds = sortedCopy(bookingSeats.findActiveSeatIds(bookingId));
        List<Seat> locked = lockSeats(seatIds);
        List<Long> stillOwned = bookingSeats.findActiveSeatIds(bookingId);
        if (!stillOwned.containsAll(seatIds)) {
            throw ApiException.conflict("These seats are no longer held by this booking.");
        }
        for (Seat seat : locked) {
            if (seat.getStatus() != SeatStatus.HELD) {
                throw ApiException.conflict("Seat " + seat.getId() + " is " + seat.getStatus() + ", not HELD.");
            }
            seat.markBooked();
        }
        booking.confirm(now);
        return toResponse(booking);
    }

    /** Cancels a hold. Releasing a seat requires still owning it, otherwise a newer holder keeps it. */
    @Transactional
    public BookingResponse cancel(long bookingId, long userId) {
        Booking booking = bookings.findByIdAndUserIdForUpdate(bookingId, userId)
                .orElseThrow(() -> ApiException.notFound("Booking " + bookingId + " was not found."));

        if (booking.getStatus() == BookingStatus.CANCELLED) {
            return toResponse(booking);
        }
        if (booking.getStatus() == BookingStatus.CONFIRMED) {
            throw ApiException.conflict("A confirmed booking cannot be cancelled.");
        }
        if (booking.getStatus() == BookingStatus.EXPIRED) {
            throw ApiException.conflict("This hold already expired.");
        }

        List<Seat> locked = lockSeats(sortedCopy(bookingSeats.findActiveSeatIds(bookingId)));
        // Re-read under the seat locks: a sweeper or a reclaim may have taken ownership meanwhile.
        List<Long> stillOwned = bookingSeats.findActiveSeatIds(bookingId);
        bookingSeats.deactivateByBookingId(bookingId);
        for (Seat seat : locked) {
            if (stillOwned.contains(seat.getId()) && seat.getStatus() == SeatStatus.HELD) {
                seat.markAvailable();
            }
        }
        booking.cancel(Instant.now());
        return toResponse(booking);
    }

    @Transactional(readOnly = true)
    public PageResponse<BookingResponse> myBookings(long userId, int page, int size) {
        Page<Booking> result = bookings.findByUserIdOrderByCreatedAtDesc(userId, PageRequest.of(page, size));
        List<Long> ids = result.getContent().stream().map(Booking::getId).toList();
        Map<Long, List<Long>> seatIdsByBooking = ids.isEmpty()
                ? Map.of()
                : bookingSeats.findAllByBookingIds(ids).stream()
                        .collect(Collectors.groupingBy(link -> link.getId().getBookingId(),
                                Collectors.mapping(link -> link.getId().getSeatId(), Collectors.toList())));
        return PageResponse.of(result.map(booking -> BookingResponse.from(booking,
                seatIdsByBooking.getOrDefault(booking.getId(), List.of()))));
    }

    @Transactional(readOnly = true)
    public BookingResponse getBooking(long bookingId, long userId) {
        Booking booking = bookings.findByIdAndUserId(bookingId, userId)
                .orElseThrow(() -> ApiException.notFound("Booking " + bookingId + " was not found."));
        return toResponse(booking);
    }

    /** Locks seats in id order - the single ordering rule every writer follows. */
    private List<Seat> lockSeats(Collection<Long> seatIds) {
        if (seatIds.isEmpty()) {
            return List.of();
        }
        return seats.lockByIds(sortedCopy(seatIds));
    }

    private Map<Long, Instant> activeHoldsBySeatId(List<Seat> locked) {
        List<Long> heldIds = locked.stream()
                .filter(seat -> seat.getStatus() == SeatStatus.HELD)
                .map(Seat::getId)
                .toList();
        if (heldIds.isEmpty()) {
            return Map.of();
        }
        return bookingSeats.findActiveHolds(BookingStatus.HELD, heldIds).stream()
                .collect(Collectors.toMap(ActiveHold::getSeatId, ActiveHold::getExpiresAt, (a, b) -> a));
    }

    private BookingResponse toResponse(Booking booking) {
        List<Long> seatIds = bookingSeats.findAllByBookingIds(List.of(booking.getId())).stream()
                .map(link -> link.getId().getSeatId())
                .toList();
        return BookingResponse.from(booking, seatIds);
    }

    private static List<Long> sortedCopy(Collection<Long> seatIds) {
        return seatIds.stream().sorted().toList();
    }

    private static List<Long> seatIdsOf(List<Seat> seats) {
        return seats.stream()
                .sorted((a, b) -> a.getSeatRow() != b.getSeatRow()
                        ? Integer.compare(a.getSeatRow(), b.getSeatRow())
                        : Integer.compare(a.getSeatNumber(), b.getSeatNumber()))
                .map(Seat::getId)
                .toList();
    }
}
