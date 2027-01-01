package com.omcryfio.notification.dto;

import com.omcryfio.notification.domain.enums.NotificationAudience;
import com.omcryfio.notification.domain.enums.NotificationDeliveryMode;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.UUID;

public record CreateAnnouncementRequest(
        @NotBlank(message = "Title is required")
        @Size(max = 120, message = "Title cannot exceed 120 characters")
        String title,
        @NotBlank(message = "Body is required")
        @Size(max = 2000, message = "Body cannot exceed 2000 characters")
        String body,
        @NotNull(message = "Audience is required")
        NotificationAudience audience,
        UUID accountId,
        @NotNull(message = "Delivery mode is required")
        NotificationDeliveryMode deliveryMode
) {
}
