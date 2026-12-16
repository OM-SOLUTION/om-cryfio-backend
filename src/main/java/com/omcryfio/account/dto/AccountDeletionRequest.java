package com.omcryfio.account.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record AccountDeletionRequest(
   @NotBlank(message = "Email is required")
   @Email(message = "Email format is invalid")
   @Size(max = 320, message = "Email cannot exceed 320 characters")
   String email
) {}

