package com.omcryfio.authentication.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record SrpLoginStartRequest(
        @NotBlank(message = "Email is required")
        @Email(message = "Email must be valid")
        @Size(max = 320, message = "Email cannot exceed 320 characters")
        String email,
        @NotBlank(message = "SRP client public value is required")
        @Size(max = 512, message = "SRP client public value cannot exceed 512 characters")
        String clientPublicValue
) {
}
