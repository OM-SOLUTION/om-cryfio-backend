package com.omcryfio.maintenance;

import com.omcryfio.common.api.ApiResponse;
import com.omcryfio.security.AdminKeyVerifier;
import com.omcryfio.security.admin.AdminCaller;
import com.omcryfio.security.admin.AdminScope;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;


@Slf4j
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/admin/maintenance")
public class AdminMaintenanceController {
    private final MaintenanceService maintenanceService;
    private final AdminKeyVerifier adminKeyVerifier;

    @PostMapping
    public ResponseEntity<ApiResponse<Void>> enable(
            HttpServletRequest httpRequest,
            @Valid @RequestBody(required = false) MaintenanceRequest request
    ) {
        AdminCaller caller = adminKeyVerifier.requireScope(httpRequest, AdminScope.OPS_MAINTENANCE);

        maintenanceService.enable(request == null ? null : request.message(), caller);
        log.warn("Maintenance mode enabled by admin key '{}'", caller.keyName());
        return ResponseEntity.ok(ApiResponse.success(
                HttpStatus.OK.value(),
                "MAINTENANCE_ENABLED",
                "Maintenance mode enabled",
                null
        ));
    }

    @DeleteMapping
    public ResponseEntity<ApiResponse<Void>> disable(HttpServletRequest httpRequest) {
        AdminCaller caller = adminKeyVerifier.requireScope(httpRequest, AdminScope.OPS_MAINTENANCE);
        maintenanceService.disable(caller);
        log.warn("Maintenance mode disabled by admin key '{}'", caller.keyName());
        return ResponseEntity.ok(ApiResponse.success(
                HttpStatus.OK.value(),
                "MAINTENANCE_DISABLED",
                "Maintenance mode disabled",
                null
        ));
    }

    public record MaintenanceRequest(
            @Size(max = 500, message = "Message cannot exceed 500 characters")
            @Pattern(regexp = "[^\\p{Cntrl}]*",message ="Message cannot contain control characters")
            String message
    ) {}
}
