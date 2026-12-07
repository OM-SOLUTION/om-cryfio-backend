package com.omcryfio.authentication.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record RefreshTokenRequest(
        @NotBlank(message = "Refresh token is required")
        @Size(max = 64, message = "Refresh token cannot exceed 64 characters")
        String refreshToken
) {}
