package com.omcryfio.resource.dto;

import com.omcryfio.resource.domain.enums.ResourceType;

import java.time.Instant;
import java.util.UUID;

public record BrowseResourceResponse(
        UUID id,
        ResourceType type,
        String name,
        String fileExtension,
        Long plaintextSizeBytes,
        Long encryptedSizeBytes,
        Instant createdAt,
        Instant updatedAt

) {}

