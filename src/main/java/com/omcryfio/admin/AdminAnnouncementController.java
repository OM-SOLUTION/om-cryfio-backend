package com.omcryfio.admin;

import com.omcryfio.common.api.ApiResponse;
import com.omcryfio.notification.dto.AnnouncementStatusResponse;
import com.omcryfio.notification.dto.CreateAnnouncementRequest;
import com.omcryfio.notification.dto.CreateAnnouncementResponse;
import com.omcryfio.notification.services.AnnouncementService;
import com.omcryfio.security.AdminKeyVerifier;
import com.omcryfio.security.admin.AdminCaller;
import com.omcryfio.security.admin.AdminScope;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/admin/notifications")
public class AdminAnnouncementController {
    private final AdminKeyVerifier adminKeyVerifier;
    private final AnnouncementService announcementService;

    @PostMapping
    public ResponseEntity<ApiResponse<CreateAnnouncementResponse>> create(
            HttpServletRequest request,
            @RequestHeader(name = "Idempotency-Key", required = false) String idempotencyKey,
            @Valid @RequestBody CreateAnnouncementRequest body
    ) {
        AdminCaller caller = adminKeyVerifier.requireScope(request, AdminScope.NOTIFICATIONS_SEND);
        CreateAnnouncementResponse result = announcementService.create(
                idempotencyKey,
                body,
                caller
        );
        HttpStatus status = result.replayed() ? HttpStatus.OK : HttpStatus.ACCEPTED;
        return ResponseEntity.status(status)
                .cacheControl(CacheControl.noStore())
                .body(ApiResponse.success(
                        status.value(),
                        "ADMIN_ANNOUNCEMENT_ACCEPTED",
                        "Announcement accepted",
                        result
                ));
    }

    @GetMapping("/{announcementId}")
    public ResponseEntity<ApiResponse<AnnouncementStatusResponse>> getStatus(
            HttpServletRequest request,
            @PathVariable UUID announcementId
    ) {
        adminKeyVerifier.requireScope(request, AdminScope.NOTIFICATIONS_SEND);
        AnnouncementStatusResponse result = announcementService.getStatus(announcementId);
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(ApiResponse.success(
                        HttpStatus.OK.value(),
                        "ADMIN_ANNOUNCEMENT_RETRIEVED",
                        "Announcement retrieved",
                        result
                ));
    }
}
