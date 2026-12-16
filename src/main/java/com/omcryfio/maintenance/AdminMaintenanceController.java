package com.omcryfio.maintenance;

import com.omcryfio.common.api.ApiResponse;
import com.omcryfio.security.AdminKeyVerifier;
import jakarta.validation.Valid;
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
            @RequestHeader(name = "X-Admin-Key", required = false) String adminKey,
            @Valid @RequestBody(required = false) MaintenanceRequest request
    ) {
        adminKeyVerifier.verify(adminKey);
        maintenanceService.enable(request == null ? null : request.message());
        log.warn("Maintenance mode enabled by admin");
        return ResponseEntity.ok(ApiResponse.success(
                HttpStatus.OK.value(),
                "MAINTENANCE_ENABLED",
                "Maintenance mode enabled",
                null
        ));
    }

    @DeleteMapping
    public ResponseEntity<ApiResponse<Void>> disable(
            @RequestHeader(name = "X-Admin-Key", required = false) String adminKey
    ) {
        adminKeyVerifier.verify(adminKey);
        maintenanceService.disable();
        log.warn("Maintenance mode disabled by admin");
        return ResponseEntity.ok(ApiResponse.success(
                HttpStatus.OK.value(),
                "MAINTENANCE_DISABLED",
                "Maintenance mode disabled",
                null
        ));
    }

    public record MaintenanceRequest(
            @Size(max = 500, message = "Message cannot exceed 500 characters")
            String message
    ) {
    }
}
