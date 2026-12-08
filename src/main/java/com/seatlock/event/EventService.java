package com.seatlock.event;

import com.seatlock.common.ApiException;
import com.seatlock.common.PageResponse;
import com.seatlock.event.dto.CreateEventRequest;
import com.seatlock.event.dto.EventResponse;
import com.seatlock.event.dto.EventSummaryResponse;
import com.seatlock.event.dto.SeatMapResponse;
import com.seatlock.event.dto.SeatResponse;
import com.seatlock.event.dto.SeatRowResponse;
import com.seatlock.user.User;
import com.seatlock.user.UserRepository;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Event creation (with seat generation) and the public read models.
 * <p>
 * Django analogue: the logic you would put in a service module or a fat serializer, kept out of the
 * view so it can be reused and unit-tested.
 */
@Service
public class EventService {

    private final EventRepository events;
    private final SeatRepository seats;
    private final UserRepository users;

    public EventService(EventRepository events, SeatRepository seats, UserRepository users) {
        this.events = events;
        this.seats = seats;
        this.users = users;
    }

    /**
     * Creates the event and its seats in one transaction: an event without a full seat grid would be
     * unsellable, so either everything is stored or nothing is.
     */
    @Transactional
    public EventResponse create(CreateEventRequest request, long adminId) {
        if (!request.startsAt().isAfter(Instant.now())) {
            throw ApiException.badRequest("Event start time must be in the future.");
        }
        User admin = users.findById(adminId)
                .orElseThrow(() -> ApiException.unauthorized("The authenticated account no longer exists."));

        Event event = new Event(
                request.name().trim(),
                request.venue().trim(),
                request.startsAt(),
                request.rows(),
                request.seatsPerRow(),
                request.price(),
                admin);
        events.save(event);

        List<Seat> generated = new ArrayList<>(event.totalSeats());
        for (int row = 1; row <= event.getRowCount(); row++) {
            for (int number = 1; number <= event.getSeatsPerRow(); number++) {
                generated.add(new Seat(event, row, number));
            }
        }
        seats.saveAll(generated);

        return EventResponse.from(event);
    }

    @Transactional(readOnly = true)
    public PageResponse<EventSummaryResponse> listUpcoming(int page, int size) {
        Pageable pageable = PageRequest.of(page, size, Sort.by(Sort.Direction.ASC, "startsAt"));
        Page<Event> upcoming = events.findByStartsAtAfter(Instant.now(), pageable);
        return PageResponse.of(upcoming.map(EventSummaryResponse::from));
    }

    /**
     * Seat availability, grouped by row so a client can render the grid without extra work.
     * <p>
     * A {@code HELD} seat still shows as HELD if its hold expired a moment ago: the sweeper clears
     * it within {@code HOLD_SWEEP_INTERVAL}, and correctness never depends on this view - the hold
     * transaction re-checks expiry under a row lock.
     */
    @Transactional(readOnly = true)
    public SeatMapResponse seatMap(long eventId) {
        Event event = events.findById(eventId)
                .orElseThrow(() -> ApiException.notFound("Event " + eventId + " was not found."));
        List<Seat> all = seats.findByEventIdOrderBySeatRowAscSeatNumberAsc(eventId);

        Map<Integer, List<Seat>> byRow = new TreeMap<>();
        int available = 0;
        int held = 0;
        int booked = 0;
        for (Seat seat : all) {
            switch (seat.getStatus()) {
                case AVAILABLE -> available++;
                case HELD -> held++;
                case BOOKED -> booked++;
            }
            byRow.computeIfAbsent(seat.getSeatRow(), row -> new ArrayList<>()).add(seat);
        }

        List<SeatRowResponse> rows = byRow.entrySet().stream()
                .map(entry -> new SeatRowResponse(entry.getKey(), entry.getValue().stream()
                        .map(SeatResponse::from)
                        .toList()))
                .toList();

        return new SeatMapResponse(
                event.getId(),
                event.getName(),
                event.getVenue(),
                event.getStartsAt(),
                event.getPrice(),
                all.size(),
                available,
                held,
                booked,
                rows);
    }
}
