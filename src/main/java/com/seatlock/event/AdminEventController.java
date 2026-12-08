package com.seatlock.event;

import com.seatlock.event.dto.CreateEventRequest;
import com.seatlock.event.dto.EventResponse;
import com.seatlock.security.CurrentUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Admin-only event management. {@code @PreAuthorize} is evaluated by method security against the
 * ROLE_ADMIN authority mapped from the token's roles claim - a USER gets 403 before the method body
 * runs.
 */
@RestController
@RequestMapping("/api/v1/admin/events")
@PreAuthorize("hasRole('ADMIN')")
@Tag(name = "Admin events", description = "Admin-only event management")
public class AdminEventController {

    private final EventService eventService;

    public AdminEventController(EventService eventService) {
        this.eventService = eventService;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Create an event and generate its seats")
    public EventResponse create(@Valid @RequestBody CreateEventRequest request, @AuthenticationPrincipal Jwt jwt) {
        return eventService.create(request, CurrentUser.id(jwt));
    }
}
