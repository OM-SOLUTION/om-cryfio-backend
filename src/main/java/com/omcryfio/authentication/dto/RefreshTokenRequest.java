package com.omcryfio.authentication.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record RefreshTokenRequest(
        @Size(max = 64, message = "Refresh token cannot exceed 64 characters")
        @NotBlank(message = "Refresh token is required")
        String refreshToken,

        @NotBlank(message = "Device refresh proof is required")
        @Size(max = 4096, message = "Device refresh proof is too long")
        String deviceRefreshProof
) {}
