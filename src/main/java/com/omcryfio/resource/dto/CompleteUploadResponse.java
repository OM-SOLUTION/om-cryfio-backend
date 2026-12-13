package com.omcryfio.resource.dto;

import com.omcryfio.resource.domain.FileVersion;
import com.omcryfio.resource.domain.enums.FileVersionStatus;

import java.time.Instant;
import java.util.UUID;

public record CompleteUploadResponse(
        UUID resourceId,
        UUID versionId,
        FileVersionStatus status
) {}
