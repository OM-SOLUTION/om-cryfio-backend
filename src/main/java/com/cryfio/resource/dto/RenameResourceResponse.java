package com.cryfio.resource.dto;

import com.cryfio.resource.domain.enums.ResourceType;

import java.time.Instant;
import java.util.UUID;

public record RenameResourceResponse(
        UUID id,
        ResourceType type,
        String name,
        String fileExtension,
        Instant updatedAt
){}
