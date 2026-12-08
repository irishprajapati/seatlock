package com.seatlock.booking;

import static org.assertj.core.api.Assertions.assertThat;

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
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * The test the whole design exists for: 50 threads want the same seat at the same instant and
 * exactly one of them may end up holding it.
 * <p>
 * They start behind a {@link CountDownLatch} so the calls genuinely overlap instead of trickling in,
 * and every thread runs its own service call, which means its own transaction and its own
 * connection from a pool sized for all 50.
 */
class SeatHoldConcurrencyTest extends IntegrationTest {

    private static final int THREADS = 50;
    private static final BigDecimal PRICE = new BigDecimal("42.00");

    @Autowired
    private BookingService bookingService;

    @Autowired
    private EventService eventService;

    @Autowired
    private UserRepository users;

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    void exactlyOneOfFiftyConcurrentHoldsWins() throws Exception {
        // Guards against @ServiceConnection silently not applying: the container's default
        // database is "test", the developer database is "seatlock".
        assertThat(jdbc.queryForObject("select current_database()", String.class)).isEqualTo("test");

        User admin = user(Role.ADMIN);
        User buyer = user(Role.USER);
        long eventId = eventService.create(new CreateEventRequest(
                "Fifty Threads", "Load Lab", Instant.now().plus(30, ChronoUnit.DAYS), 1, 1, PRICE),
                admin.getId()).id();
        long seatId = seatId(eventId);

        ExecutorService pool = Executors.newFixedThreadPool(THREADS);
        CountDownLatch ready = new CountDownLatch(THREADS);
        CountDownLatch start = new CountDownLatch(1);
        AtomicInteger holds = new AtomicInteger();
        AtomicInteger conflicts = new AtomicInteger();
        List<String> unexpected = new ArrayList<>();

        try {
            List<Future<?>> results = new ArrayList<>(THREADS);
            for (int i = 0; i < THREADS; i++) {
                results.add(pool.submit(() -> {
                    ready.countDown();
                    start.await();
                    try {
                        bookingService.hold(eventId, new HoldSeatsRequest(List.of(seatId)), buyer.getId());
                        holds.incrementAndGet();
                    } catch (ApiException expected) {
                        if (expected.getStatus() == HttpStatus.CONFLICT) {
                            conflicts.incrementAndGet();
                        } else {
                            synchronized (unexpected) {
                                unexpected.add(expected.getStatus() + ": " + expected.getMessage());
                            }
                        }
                    } catch (RuntimeException failure) {
                        synchronized (unexpected) {
                            unexpected.add(failure.getClass().getSimpleName() + ": " + failure.getMessage());
                        }
                    }
                    return null;
                }));
            }

            assertThat(ready.await(30, TimeUnit.SECONDS)).isTrue();
            start.countDown();
            for (Future<?> result : results) {
                result.get(120, TimeUnit.SECONDS);
            }
        } finally {
            pool.shutdownNow();
        }

        assertThat(unexpected).as("no deadlocks, lock timeouts or 500s").isEmpty();
        assertThat(holds).as("exactly one successful hold").hasValue(1);
        assertThat(conflicts).as("every other thread rejected").hasValue(THREADS - 1);

        // The database agrees: one active owner, one seat that is HELD, exactly one booking.
        assertThat(jdbc.queryForObject(
                "select count(*) from booking_seats where seat_id = ? and active = true", Integer.class, seatId))
                .isEqualTo(1);
        assertThat(jdbc.queryForObject("select status from seats where id = ?", String.class, seatId))
                .isEqualTo("HELD");
        assertThat(bookingCount(eventId)).isEqualTo(1);
    }

    private int bookingCount(long eventId) {
        return jdbc.queryForObject("select count(*) from bookings where event_id = ?", Integer.class, eventId);
    }

    private long seatId(long eventId) {
        return jdbc.queryForObject(
                "select id from seats where event_id = ? and seat_row = 1 and seat_number = 1", Long.class, eventId);
    }

    private User user(Role role) {
        return users.save(new User(
                role.name().toLowerCase() + "-" + UUID.randomUUID() + "@test.local",
                "$2a$10$notarealhashonlystoredforfixtures0000000000000000000000000",
                role.name() + " Fixture",
                role));
    }
}
