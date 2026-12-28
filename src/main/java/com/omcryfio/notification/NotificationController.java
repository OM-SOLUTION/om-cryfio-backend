package com.omcryfio.notification;

import com.omcryfio.authentication.session.AuthenticatedSession;
import com.omcryfio.common.api.ApiResponse;
import com.omcryfio.notification.dto.InboxResponse;
import com.omcryfio.notification.dto.MarkAllReadResponse;
import com.omcryfio.notification.services.NotificationService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/notifications")
public class NotificationController {
    private final NotificationService notificationService;

    @GetMapping
    public ResponseEntity<ApiResponse<InboxResponse>> list(
            @AuthenticationPrincipal AuthenticatedSession currentSession,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        InboxResponse result = notificationService.list(
                currentSession.accountId(),
                page,
                size
        );
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(ApiResponse.success(
                        HttpStatus.OK.value(),
                        "NOTIFICATIONS_RETRIEVED",
                        "Notifications retrieved",
                        result
                ));
    }

    @PatchMapping("/{notificationId}/read")
    public ResponseEntity<ApiResponse<Void>> markAsRead(
            @AuthenticationPrincipal AuthenticatedSession currentSession,
            @PathVariable UUID notificationId
    ) {
        notificationService.markAsRead(currentSession.accountId(), notificationId);
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(ApiResponse.success(
                        HttpStatus.OK.value(),
                        "NOTIFICATION_READ",
                        "Notification marked as read",
                        null
                ));
    }

    @PatchMapping("/read-all")
    public ResponseEntity<ApiResponse<MarkAllReadResponse>> markAllAsRead(
            @AuthenticationPrincipal AuthenticatedSession currentSession
    ) {
        int updated = notificationService.markAllRead(currentSession.accountId());
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(ApiResponse.success(
                        HttpStatus.OK.value(),
                        "NOTIFICATIONS_READ",
                        "Notifications marked as read",
                        new MarkAllReadResponse(updated)
                ));
    }

}
