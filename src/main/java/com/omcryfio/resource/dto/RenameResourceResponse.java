package com.omcryfio.resource.dto;

import com.omcryfio.resource.domain.enums.ResourceType;

import java.time.Instant;
import java.util.UUID;

public record RenameResourceResponse(
        UUID id,
        ResourceType type,
        String name,
        String fileExtension,
        Instant updatedAt
){}
