package com.omcryfio.resource.dto;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record InitializeUploadResponse(
        UUID resourceId,
        UUID versionId,
        String uploadUrl,
        Instant uploadUrlExpiresAt,
        long blockSizeBytes,
        int blockCount,
        String storageServiceVersion
) {}
