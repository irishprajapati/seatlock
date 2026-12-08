package com.seatlock.auth.dto;

import com.seatlock.user.dto.UserResponse;
import io.swagger.v3.oas.annotations.media.Schema;

public record AuthResponse(
        @Schema(description = "Signed JWT to send as 'Authorization: Bearer <token>'") String accessToken,
        String tokenType,
        @Schema(description = "Token lifetime in seconds") long expiresIn,
        UserResponse user) {
}
