package com.omcryfio.admin;

import com.omcryfio.admin.dto.AdminAuditEventResponse;
import com.omcryfio.admin.dto.AdminPageResponse;
import com.omcryfio.admin.services.AdminAuditService;
import com.omcryfio.audit.AuditAction;
import com.omcryfio.audit.AuditResult;
import com.omcryfio.common.api.ApiResponse;
import com.omcryfio.security.AdminKeyVerifier;
import com.omcryfio.security.admin.AdminScope;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.UUID;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/admin/audit-events")
public class AdminAuditController {
    private final AdminKeyVerifier adminKeyVerifier;
    private final AdminAuditService adminAuditService;

    @GetMapping
    public ResponseEntity<ApiResponse<AdminPageResponse<AdminAuditEventResponse>>> search(
            HttpServletRequest request,
            @RequestParam(required = false) AuditAction action,
            @RequestParam(required = false) String keyName,
            @RequestParam(required = false) String actingUser,
            @RequestParam(required = false) UUID targetAccountId,
            @RequestParam(required = false) AuditResult result,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant to,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "50") int size
    ) {
        adminKeyVerifier.requireScope(request, AdminScope.AUDIT_READ);
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(
                        ApiResponse.success(
                                HttpStatus.OK.value(),
                                "ADMIN_AUDIT_EVENTS_RETRIEVED",
                                "Audit events retrieved",
                                adminAuditService.search(
                                        action,
                                        keyName,
                                        actingUser,
                                        targetAccountId,
                                        result,
                                        from,
                                        to,
                                        page,
                                        size
                                )
                        )
                );
    }
}
