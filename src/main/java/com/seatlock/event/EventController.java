package com.seatlock.event;

import com.seatlock.common.PageResponse;
import com.seatlock.event.dto.EventSummaryResponse;
import com.seatlock.event.dto.SeatMapResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Public, unauthenticated event browsing.
 * <p>
 * {@code @Validated} activates the {@code @Min}/{@code @Max} checks on parameters; a violation
 * becomes a 400 problem+json through the global handler.
 */
@RestController
@RequestMapping("/api/v1/events")
@Validated
@Tag(name = "Events", description = "Public event browsing and seat availability")
public class EventController {

    private final EventService eventService;

    public EventController(EventService eventService) {
        this.eventService = eventService;
    }

    @GetMapping
    @Operation(summary = "List upcoming events, soonest first")
    public PageResponse<EventSummaryResponse> listUpcoming(
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        return eventService.listUpcoming(page, size);
    }

    @GetMapping("/{eventId}/seats")
    @Operation(summary = "Seat map for one event with availability counts")
    public SeatMapResponse seatMap(@PathVariable long eventId) {
        return eventService.seatMap(eventId);
    }
}
