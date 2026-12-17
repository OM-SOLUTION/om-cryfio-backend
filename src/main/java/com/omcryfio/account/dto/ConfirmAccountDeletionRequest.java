package com.omcryfio.account.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record ConfirmAccountDeletionRequest(
        @NotBlank(message = "Email is required")
        @Email(message = "Email format is invalid")
        @Size(max = 320, message = "Email cannot exceed 320 characters")
        String email,
        @NotBlank(message = "Deletion code is required")
        @Pattern(regexp = "^\\d{6}$", message = "Deletion code must contain exactly six digits")
        String code
) {}

