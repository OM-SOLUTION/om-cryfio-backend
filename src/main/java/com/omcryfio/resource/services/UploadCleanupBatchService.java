package com.omcryfio.resource.services;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class UploadCleanupBatchService {
    private static final Duration RETRY_INTERVAL = Duration.ofMinutes(10);
    private final UploadCleanupService uploadCleanupService;

    /**
     * Runs one bounded batch. This method must be called through the Spring bean and without an existing transaction.
     */
    @Transactional(propagation = Propagation.NEVER)
    public CleanupBatchResult runOnce(int batchSize) {
        if (batchSize < 1 || batchSize > 1000) {
            throw new IllegalArgumentException("Batch size must be between 1 and 1000");
        }
        int marked = 0;
        int attempted = 0;
        int storageCallsSucceeded = 0;
        int retryRequired = 0;
        int errors = 0;

        for(UUID versionId : uploadCleanupService.findCandidates(batchSize)){
            try{
                if (uploadCleanupService.markForCleanup(versionId)){
                    marked++;
                }
            } catch (RuntimeException exception) {
                errors++;
                log.warn("Could not mark upload {} for cleanup", versionId, exception);
            }
        }
        Instant retryBefore = Instant.now().minus(RETRY_INTERVAL);
        for(UUID versionId : uploadCleanupService.findDueCleanupAttempts(batchSize,retryBefore)){
            try{
                if(!uploadCleanupService.claimCleanupAttempt(versionId,retryBefore)){
                    continue;
                }
                attempted++;
                UploadCleanupService.CleanupAttemptResult result = uploadCleanupService.cleanupStorageOnce(versionId);

                if (result == UploadCleanupService.CleanupAttemptResult.STORAGE_CALL_SUCCEEDED) {
                    if(uploadCleanupService.finishCleanup(versionId)) {
                        storageCallsSucceeded++;
                    }
                } else if (result == UploadCleanupService.CleanupAttemptResult.RETRY_REQUIRED) {
                    retryRequired++;
                }

            }catch (RuntimeException exception){
                errors++;
                log.warn("Cleanup batch failed for upload {}", versionId, exception);
            }
        }
        return new CleanupBatchResult(
            marked,
            attempted,
            storageCallsSucceeded,
            retryRequired,
            errors
        );
    }


    public record CleanupBatchResult(
            int marked,
            int attempted,
            int storageCallsSucceeded,
            int retryRequired,
            int errors
    ) {
    }
}
