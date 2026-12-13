package com.omcryfio.resource;

import com.omcryfio.maintenance.MaintenanceService;
import com.omcryfio.resource.services.UploadCleanupBatchService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "omcryfio.upload-cleanup.scheduler-enabled", havingValue = "true")
public class UploadCleanupScheduler {
    private final UploadCleanupBatchService uploadCleanupBatchService;
    private final MaintenanceService maintenanceService;

    @Scheduled(
            initialDelayString = "${omcryfio.upload-cleanup.initial-delay-ms:300000}",
            fixedDelayString = "${omcryfio.upload-cleanup.fixed-delay-ms:300000}"
    )
    public void runCleanup() {
        try {
            if (maintenanceService.shouldPauseUploadCleanup()) {
                log.info("Upload cleanup paused: maintenance is on, ended less than 30 minutes ago, or the server started less than 30 minutes ago");
                return;
            }
            UploadCleanupBatchService.CleanupBatchResult result = uploadCleanupBatchService.runOnce(100);
            log.info(
                    "Upload cleanup finished: marked={}, attempted={}, storageCallsSucceeded={}, retryRequired={}, errors={}",
                    result.marked(),
                    result.attempted(),
                    result.storageCallsSucceeded(),
                    result.retryRequired(),
                    result.errors()
            );
        } catch (RuntimeException exception) {
            log.error("Upload cleanup batch failed", exception);
        }
    }

}
