package com.omcryfio.maintenance;

import com.omcryfio.common.api.ApiResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Optional;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/status")
public class StatusController {
    private final MaintenanceService maintenanceService;

    @GetMapping
    public ResponseEntity<ApiResponse<StatusResponse>> getStatus() {
        Optional<String> message = maintenanceService.currentMessage();
        StatusResponse result = new StatusResponse(message.isPresent(), message.orElse(null));
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(ApiResponse.success(
                        HttpStatus.OK.value(),
                        "STATUS_RETRIEVED",
                        "Service status retrieved successfully",
                        result
                ));
    }

    public record StatusResponse(boolean maintenance, String message) {
    }
}
