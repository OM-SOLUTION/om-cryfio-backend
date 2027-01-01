package com.omcryfio.notification.dto;

import com.omcryfio.notification.domain.NotificationAnnouncement;
import com.omcryfio.notification.domain.enums.AnnouncementStatus;
import com.omcryfio.notification.domain.enums.NotificationAudience;
import com.omcryfio.notification.domain.enums.NotificationDeliveryMode;

import java.time.Instant;
import java.util.UUID;

public record AnnouncementStatusResponse(
        UUID announcementId,
        AnnouncementStatus status,
        NotificationAudience audience,
        NotificationDeliveryMode deliveryMode,
        Instant createdAt,
        Instant completedAt
) {
    public static AnnouncementStatusResponse from(
            NotificationAnnouncement announcement
    ) {
        return new AnnouncementStatusResponse(
                announcement.getId(),
                announcement.getStatus(),
                announcement.getAudience(),
                announcement.getDeliveryMode(),
                announcement.getCreatedAt(),
                announcement.getCompletedAt()
        );
    }
}
