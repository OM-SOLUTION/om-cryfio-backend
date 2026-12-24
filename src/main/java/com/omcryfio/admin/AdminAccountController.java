package com.omcryfio.admin;

import com.omcryfio.account.domain.enums.AccountStatus;
import com.omcryfio.admin.dto.AdminAccountDetailResponse;
import com.omcryfio.admin.dto.AdminAccountSummaryResponse;
import com.omcryfio.admin.dto.AdminPageResponse;
import com.omcryfio.admin.services.AdminAccountService;
import com.omcryfio.admin.services.AdminSessionService;
import com.omcryfio.common.api.ApiResponse;
import com.omcryfio.security.AdminKeyVerifier;
import com.omcryfio.security.admin.AdminCaller;
import com.omcryfio.security.admin.AdminScope;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/admin/accounts")
public class AdminAccountController {
    private final AdminKeyVerifier adminKeyVerifier;
    private final AdminAccountService adminAccountService;
    private final AdminSessionService adminSessionService;

    @GetMapping
    public ResponseEntity<ApiResponse<AdminPageResponse<AdminAccountSummaryResponse>>> search(
            HttpServletRequest request,
            @RequestParam(required = false) String email,
            @RequestParam(required = false) AccountStatus status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        adminKeyVerifier.requireScope(request, AdminScope.ACCOUNTS_READ);
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(ApiResponse.success(
                        HttpStatus.OK.value(),
                        "ADMIN_ACCOUNTS_RETRIEVED",
                        "Accounts retrieved",
                        adminAccountService.search(email, status, page, size)
                ));
    }

    @GetMapping("/{accountId}")
    public ResponseEntity<ApiResponse<AdminAccountDetailResponse>> get(
            HttpServletRequest request,
            @PathVariable UUID accountId
    ) {
        adminKeyVerifier.requireScope(request, AdminScope.ACCOUNTS_READ);
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(ApiResponse.success(
                        HttpStatus.OK.value(),
                        "ADMIN_ACCOUNT_RETRIEVED",
                        "Account retrieved",
                        adminAccountService.get(accountId)
                ));
    }

    @DeleteMapping("/{accountId}/sessions")
    public ResponseEntity<ApiResponse<RevokeSessionsResponse>> revokeSessions(
            HttpServletRequest request,
            @PathVariable UUID accountId
    ) {
        AdminCaller caller = adminKeyVerifier.requireScope(request, AdminScope.ACCOUNTS_SUSPEND);
        int revokedSessions = adminSessionService.revokeAllSessions(accountId, caller);
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(ApiResponse.success(
                        HttpStatus.OK.value(),
                        "ADMIN_ACCOUNT_SESSIONS_REVOKED",
                        "Account sessions revoked",
                        new RevokeSessionsResponse(revokedSessions)
                ));
    }

    public record RevokeSessionsResponse(
            int revokedSessions
    ) {}
}
