package com.omcryfio.resource.dto;

import java.time.Instant;
import java.util.UUID;

public record RecycleBinFileResponse(
        UUID id,
        String name,
        String fileExtension,
        UUID parentFolderId,
        Instant deletedAt
) {}
