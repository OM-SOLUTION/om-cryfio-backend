package com.omcryfio.resource.dto;

import java.time.Instant;
import java.util.UUID;

public record UploadHeartbeatResponse(
        UUID versionId,
        Instant lastClientActivityAt
) {
}
