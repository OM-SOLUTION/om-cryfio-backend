package com.cryfio.resource.dto;

import com.cryfio.resource.domain.enums.ResourceType;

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

