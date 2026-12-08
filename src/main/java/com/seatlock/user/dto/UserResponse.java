package com.seatlock.user.dto;

import com.seatlock.user.User;

/**
 * DTO = the API contract. Entities never leave the service layer, so a schema change cannot
 * accidentally change the JSON.
 * <p>
 * Django analogue: a DRF {@code Serializer} with only the safe fields exposed.
 */
public record UserResponse(Long id, String email, String fullName, String role) {

    public static UserResponse from(User user) {
        return new UserResponse(user.getId(), user.getEmail(), user.getFullName(), user.getRole().name());
    }
}
