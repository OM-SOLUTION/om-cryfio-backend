package com.omcryfio.notification.dto;

import java.util.List;

public record InboxResponse(
        List<NotificationResponse> items,
        int page,
        int size,
        boolean hasNext,
        long unreadCount
) {
}
