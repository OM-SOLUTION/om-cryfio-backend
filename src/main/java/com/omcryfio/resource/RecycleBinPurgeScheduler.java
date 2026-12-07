package com.omcryfio.resource;

import com.omcryfio.resource.services.RecycleBinPurgeBatchService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "omcryfio.recycle-bin-purge.scheduler-enabled", havingValue = "true")
public class RecycleBinPurgeScheduler {
    private final RecycleBinPurgeBatchService recycleBinPurgeBatchService;
    @Scheduled(
            initialDelayString = "${omcryfio.recycle-bin-purge.initial-delay-ms:300000}",
            fixedDelayString = "${omcryfio.recycle-bin-purge.fixed-delay-ms:300000}"
    )
    public void runPurge(){
        try{
            RecycleBinPurgeBatchService.PurgeBatchResult result = recycleBinPurgeBatchService.runOnce(100);
            log.info("Recycle bin purge batch: {}", result);
        } catch (RuntimeException exception) {
            log.error("Recycle bin purge batch failed", exception);
        }
    }
}
