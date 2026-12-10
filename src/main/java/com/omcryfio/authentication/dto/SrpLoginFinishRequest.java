package com.omcryfio.authentication.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record SrpLoginFinishRequest(
        @NotBlank(message = "Challenge ID is required")
        @Size(max = 64, message = "Challenge ID cannot exceed 64 characters")
        String challengeId,
        @NotBlank(message = "SRP client proof is required")
        @Size(max = 44, message = "SRP client proof cannot exceed 44 characters")
        String clientProof,
        @NotBlank(message = "Device name is required")
        @Size(max = 128, message = "Device name connot exceed 128 charaters")
        String deviceName,
        @NotBlank(message = "Device public key is required")
        @Size(max = 1024, message = "Device public key is too long")
        String devicePublicJwk,
        @NotBlank(message = "Device login proof is required")
        @Size(max = 4096, message = "Device login proof is too long")
        String deviceLoginProof
) {
}
