package com.omcryfio.resource.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record RenameResourceRequest(
        @NotBlank(message = "Name is required")
        @Size(max = 255,message = "Name cannot exceed 255 characters")
        String name
) {}
