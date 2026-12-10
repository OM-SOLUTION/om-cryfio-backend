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
public class RecycleBinPurgeBatchService {
    private static final Duration RETRY_INTERVAL = Duration.ofMinutes(10);
    private final RecycleBinPurgeService recycleBinPurgeService;
    private final RecycleBinStoragePurgeService recycleBinStoragePurgeService;

    @Transactional(propagation = Propagation.NEVER)
    public PurgeBatchResult runOnce(int batchSize){
        if(batchSize < 1 || batchSize > 1000){
            throw new IllegalArgumentException("Batch size must be between 1 and 1000");
        }
        int marked = 0;
        int attempted = 0;
        int completed = 0;
        int retryRequired = 0;
        int errors = 0;

        for (UUID resourceId : recycleBinPurgeService.findCandidates(batchSize)){
            try{
                if(recycleBinPurgeService.markForPurge(resourceId)){
                    marked++;
                }
            } catch (RuntimeException exception) {
                errors++;
                log.warn("Could not mark resource {} for purge", resourceId, exception);
            }
        }
        Instant retryBefore = Instant.now().minus(RETRY_INTERVAL);
        for(UUID resourceId : recycleBinPurgeService.findDuePurgeAttempts(batchSize,retryBefore)){
            try{
                if(!recycleBinPurgeService.claimPurgeAttempt(resourceId,retryBefore)){
                    continue;
                }
                attempted++;
                RecycleBinStoragePurgeService.PurgeStorageResult  result = recycleBinStoragePurgeService.deleteStoredObjects(resourceId);
                if(result == RecycleBinStoragePurgeService.PurgeStorageResult.STORAGE_CALLS_SUCCEEDED){
                    if(recycleBinPurgeService.finishPurge(resourceId)){
                        completed++;
                    }
                } else if (result == RecycleBinStoragePurgeService.PurgeStorageResult.RETRY_REQUIRED){
                    retryRequired++;
                }
            }catch (RuntimeException exception){
                errors++;
                log.warn("Purge failed for resource {}", resourceId, exception);
            }
        }
        return new PurgeBatchResult(
                marked,
                attempted,
                completed,
                retryRequired,
                errors
        );
    }


    public record PurgeBatchResult(
            int marked,
            int attempted,
            int completed,
            int retryRequired,
            int errors
    ) {
    }
}
