package com.omcryfio.notification.dto;

import com.omcryfio.notification.domain.enums.AnnouncementStatus;

import java.util.UUID;

public record CreateAnnouncementResponse(
        UUID announcementId,
        AnnouncementStatus status,
        boolean replayed
) {
}
