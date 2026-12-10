package com.omcryfio.resource.dto;

import java.time.Instant;
import java.util.UUID;

public record MoveResourceResponse(
        UUID id,
        UUID parentFolderId,
        Instant updatedAt
){}
