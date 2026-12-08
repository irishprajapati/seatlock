package com.seatlock.booking;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.everyItem;
import static org.hamcrest.Matchers.is;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.seatlock.booking.dto.BookingResponse;
import com.seatlock.booking.dto.HoldSeatsRequest;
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
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.JwtRequestPostProcessor;
import org.springframework.test.web.servlet.MockMvc;

/**
 * Ownership is enforced at the query level ({@code where user_id = :userId}), so another user's
 * booking id is simply not found - 404 rather than 403, which avoids confirming that the id exists.
 * <p>
 * The write paths are what matter: a foreign confirm or cancel must neither change the booking nor
 * touch the seat it holds. Reads are covered by the owner-scoped list, which is asserted last.
 * <p>
 * {@code jwt()} from spring-security-test installs a real {@code JwtAuthenticationToken}, so the
 * production filter chain runs without minting tokens through the login endpoint.
 */
@AutoConfigureMockMvc
class CrossUserBookingAccessTest extends IntegrationTest {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private BookingService bookingService;

    @Autowired
    private EventService eventService;

    @Autowired
    private UserRepository users;

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    void anotherUserCannotConfirmOrCancelMyBooking() throws Exception {
        User admin = user(Role.ADMIN);
        User owner = user(Role.USER);
        User intruder = user(Role.USER);
        long eventId = eventService.create(new CreateEventRequest(
                "Ownership", "Lab", Instant.now().plus(5, ChronoUnit.DAYS), 2, 2, new BigDecimal("10.00")),
                admin.getId()).id();

        long seatToConfirm = jdbcSeatId(eventId, 1, 1);
        long seatToCancel = jdbcSeatId(eventId, 1, 2);
        BookingResponse confirmable = bookingService.hold(
                eventId, new HoldSeatsRequest(List.of(seatToConfirm)), owner.getId());
        BookingResponse cancellable = bookingService.hold(
                eventId, new HoldSeatsRequest(List.of(seatToCancel)), owner.getId());

        // Confirm: the intruder's attempt is a 404 and leaves the hold and its seat alone.
        mvc.perform(post("/api/v1/bookings/{id}/confirm", confirmable.id()).with(as(intruder)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404));
        assertThat(seatStatus(seatToConfirm)).isEqualTo("HELD");

        mvc.perform(post("/api/v1/bookings/{id}/confirm", confirmable.id()).with(as(owner)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(confirmable.id()))
                .andExpect(jsonPath("$.status").value("CONFIRMED"));
        assertThat(seatStatus(seatToConfirm)).isEqualTo("BOOKED");

        // Cancel: same rule, and the failed attempt must not release the seat back to the pool.
        mvc.perform(delete("/api/v1/bookings/{id}", cancellable.id()).with(as(intruder)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404));
        assertThat(seatStatus(seatToCancel)).isEqualTo("HELD");

        mvc.perform(delete("/api/v1/bookings/{id}", cancellable.id()).with(as(owner)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(cancellable.id()))
                .andExpect(jsonPath("$.status").value("CANCELLED"));
        assertThat(seatStatus(seatToCancel)).isEqualTo("AVAILABLE");

        // Reads are owner-scoped too: the list is the only read path, and it shows each side its own.
        mvc.perform(get("/api/v1/bookings").with(as(intruder)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(0));
        mvc.perform(get("/api/v1/bookings").with(as(owner)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.content[*].eventId", everyItem(is((int) eventId))));
    }

    private long jdbcSeatId(long eventId, int row, int number) {
        return jdbc.queryForObject(
                "select id from seats where event_id = ? and seat_row = ? and seat_number = ?",
                Long.class, eventId, row, number);
    }

    private String seatStatus(long seatId) {
        return jdbc.queryForObject("select status from seats where id = ?", String.class, seatId);
    }

    private static JwtRequestPostProcessor as(User user) {
        return jwt().jwt(token -> token
                .subject(user.getId().toString())
                .claim("roles", List.of(user.getRole().name())));
    }

    private User user(Role role) {
        return users.save(new User(
                role.name().toLowerCase() + "-" + UUID.randomUUID() + "@test.local",
                "$2a$10$notarealhashonlystoredforfixtures0000000000000000000000000",
                role.name() + " Fixture",
                role));
    }
}
