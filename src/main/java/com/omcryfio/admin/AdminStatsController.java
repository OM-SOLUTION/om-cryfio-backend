package com.omcryfio.admin;

import com.omcryfio.admin.dto.AdminStatsResponse;
import com.omcryfio.admin.services.AdminStatsService;
import com.omcryfio.common.api.ApiResponse;
import com.omcryfio.security.AdminKeyVerifier;
import com.omcryfio.security.admin.AdminScope;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/admin/stats")
public class AdminStatsController {
    private final AdminKeyVerifier adminKeyVerifier;
    private final AdminStatsService adminStatsService;

    @GetMapping
    public ResponseEntity<ApiResponse<AdminStatsResponse>> stats(HttpServletRequest request) {
        adminKeyVerifier.requireScope(request, AdminScope.STATS_READ);
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(ApiResponse.success(
                        HttpStatus.OK.value(),
                        "ADMIN_STATS_RETRIEVED",
                        "Stats retrieved",
                        adminStatsService.getStats()
                ));
    }
}
