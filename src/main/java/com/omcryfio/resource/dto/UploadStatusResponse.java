package com.omcryfio.resource.dto;

import java.util.UUID;

public record UploadStatusResponse(
        UUID resourceId,
        UUID versionId,
        UploadStatus status
) {
    public enum UploadStatus {
        PENDING_UPLOAD,
        VERIFYING,
        ACTIVE,
        FAILED,
        CLEANUP_PENDING,
        CLEANED
    }
}
