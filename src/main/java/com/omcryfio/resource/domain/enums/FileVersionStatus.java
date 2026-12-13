package com.omcryfio.resource.domain.enums;

import java.util.List;

public enum FileVersionStatus {
    PENDING_UPLOAD,
    VERIFYING,
    ACTIVE,
    CLEANUP_PENDING,
    CLEANED;
    public static final List<FileVersionStatus> COUNTED_IN_QUOTA = List.of(
            PENDING_UPLOAD,
            VERIFYING,
            CLEANUP_PENDING,
            ACTIVE
    );
}
