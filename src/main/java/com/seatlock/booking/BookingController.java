package com.seatlock.booking;

import com.seatlock.booking.dto.BookingResponse;
import com.seatlock.common.PageResponse;
import com.seatlock.security.CurrentUser;
import com.seatlock.booking.dto.HoldSeatsRequest;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Hold, confirm, cancel and list. Every operation is scoped to the caller's own user id, which is
 * read from the token subject - never from the request.
 */
@RestController
@RequestMapping("/api/v1")
@Validated
@Tag(name = "Bookings", description = "Seat holds, confirmation and cancellation")
public class BookingController {

    private final BookingService bookingService;

    public BookingController(BookingService bookingService) {
        this.bookingService = bookingService;
    }

    @PostMapping("/events/{eventId}/holds")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Hold 1-6 seats for a few minutes")
    public BookingResponse hold(@PathVariable long eventId,
                                @Valid @RequestBody HoldSeatsRequest request,
                                @AuthenticationPrincipal Jwt jwt) {
        return bookingService.hold(eventId, request, CurrentUser.id(jwt));
    }

    @PostMapping("/bookings/{bookingId}/confirm")
    @Operation(summary = "Confirm a hold into a booking (idempotent)")
    public BookingResponse confirm(@PathVariable long bookingId, @AuthenticationPrincipal Jwt jwt) {
        return bookingService.confirm(bookingId, CurrentUser.id(jwt));
    }

    @DeleteMapping("/bookings/{bookingId}")
    @Operation(summary = "Cancel a hold")
    public BookingResponse cancel(@PathVariable long bookingId, @AuthenticationPrincipal Jwt jwt) {
        return bookingService.cancel(bookingId, CurrentUser.id(jwt));
    }

    @GetMapping("/bookings")
    @Operation(summary = "List my bookings, newest first")
    public PageResponse<BookingResponse> myBookings(@RequestParam(defaultValue = "0") @Min(0) int page,
                                                    @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size,
                                                    @AuthenticationPrincipal Jwt jwt) {
        return bookingService.myBookings(CurrentUser.id(jwt), page, size);
    }

    @GetMapping("/bookings/{bookingId}")
    @Operation(summary = "Get one of my bookings")
    public BookingResponse getBooking(@PathVariable long bookingId, @AuthenticationPrincipal Jwt jwt) {
        return bookingService.getBooking(bookingId, CurrentUser.id(jwt));
    }
}
