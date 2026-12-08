package com.seatlock.booking;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.seatlock.booking.dto.BookingResponse;
import com.seatlock.booking.dto.HoldSeatsRequest;
import com.seatlock.common.ApiException;
import com.seatlock.event.EventService;
import com.seatlock.event.dto.CreateEventRequest;
import com.seatlock.support.IntegrationTest;
import com.seatlock.user.Role;
import com.seatlock.user.User;
import com.seatlock.user.UserRepository;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Expiry rules, exercised without waiting five minutes and without relying on the scheduler:
 * the hold is aged in the database exactly as a real expired hold would look.
 */
class HoldExpiryTest extends IntegrationTest {

    private static final BigDecimal PRICE = new BigDecimal("19.99");

    @Autowired
    private BookingService bookingService;

    @Autowired
    private HoldExpiryService holdExpiryService;

    @Autowired
    private EventService eventService;

    @Autowired
    private UserRepository users;

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    void expiredHoldCannotBeConfirmedEvenBeforeTheSweeperRuns() {
        User admin = user(Role.ADMIN);
        User buyer = user(Role.USER);
        long eventId = event(admin);
        long seatId = seatId(eventId);
        BookingResponse hold = bookingService.hold(eventId, request(seatId), buyer.getId());

        ageHoldIntoThePast(hold.id());

        // Still HELD in the database: the sweeper has not run, so this is the dangerous window.
        assertThat(bookingStatus(hold.id())).isEqualTo("HELD");
        assertThat(seatStatus(seatId)).isEqualTo("HELD");

        assertThatThrownBy(() -> bookingService.confirm(hold.id(), buyer.getId()))
                .isInstanceOf(ApiException.class)
                .hasMessageContaining("expired")
                .satisfies(thrown -> assertThat(((ApiException) thrown).getStatus())
                        .isEqualTo(HttpStatus.CONFLICT));

        // Nothing was booked.
        assertThat(seatStatus(seatId)).isEqualTo("HELD");
        assertThat(bookingStatus(hold.id())).isEqualTo("HELD");
    }

    @Test
    void sweeperExpiresTheHoldWithoutStealingASeatSomeoneElseAlreadyTook() {
        User admin = user(Role.ADMIN);
        User first = user(Role.USER);
        User second = user(Role.USER);
        long eventId = event(admin);
        long seatId = seatId(eventId);

        BookingResponse staleHold = bookingService.hold(eventId, request(seatId), first.getId());
        ageHoldIntoThePast(staleHold.id());

        // Reclaim happens under the seat lock, before any sweep.
        BookingResponse newHold = bookingService.hold(eventId, request(seatId), second.getId());
        assertThat(newHold.status()).isEqualTo("HELD");

        // Now the sweeper catches up with the old hold.
        assertThat(holdExpiryService.expire(staleHold.id())).isTrue();

        assertThat(bookingStatus(staleHold.id())).isEqualTo("EXPIRED");
        assertThat(seatStatus(seatId)).as("the new holder keeps the seat").isEqualTo("HELD");
        assertThat(jdbc.queryForList(
                "select booking_id from booking_seats where seat_id = ? and active = true", Long.class, seatId))
                .containsExactly(newHold.id());
        assertThat(bookingService.confirm(newHold.id(), second.getId()).status()).isEqualTo("CONFIRMED");
    }

    private void ageHoldIntoThePast(long bookingId) {
        // created_at moves too: ck_bookings_expiry requires expires_at > created_at.
        jdbc.update("""
                update bookings
                set created_at = now() - interval '10 minutes',
                    expires_at = now() - interval '5 minutes'
                where id = ?
                """, bookingId);
    }

    private long event(User admin) {
        return eventService.create(new CreateEventRequest(
                "Expiry Lab", "Lab", Instant.now().plus(10, ChronoUnit.DAYS), 2, 2, PRICE), admin.getId()).id();
    }

    private long seatId(long eventId) {
        return jdbc.queryForObject(
                "select id from seats where event_id = ? and seat_row = 1 and seat_number = 1", Long.class, eventId);
    }

    private String bookingStatus(long bookingId) {
        return jdbc.queryForObject("select status from bookings where id = ?", String.class, bookingId);
    }

    private String seatStatus(long seatId) {
        return jdbc.queryForObject("select status from seats where id = ?", String.class, seatId);
    }

    private static HoldSeatsRequest request(long seatId) {
        return new HoldSeatsRequest(List.of(seatId));
    }

    private User user(Role role) {
        return users.save(new User(
                role.name().toLowerCase() + "-" + UUID.randomUUID() + "@test.local",
                "$2a$10$notarealhashonlystoredforfixtures0000000000000000000000000",
                role.name() + " Fixture",
                role));
    }
}
