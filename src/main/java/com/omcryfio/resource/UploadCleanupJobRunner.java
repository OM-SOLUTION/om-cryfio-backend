package com.omcryfio.resource;

import com.omcryfio.resource.services.UploadCleanupBatchService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "omcryfio.upload-cleanup.run-once",havingValue = "true")
public class UploadCleanupJobRunner implements ApplicationRunner {
    private final UploadCleanupBatchService uploadCleanupBatchService;

    @Override
    public void run(ApplicationArguments args){
        UploadCleanupBatchService.CleanupBatchResult result = uploadCleanupBatchService.runOnce(100);
        log.info(
                "Upload cleanup finished: marked={}, attempted={}, storageCallsSucceeded={}, retryRequired={}, errors={}",
                result.marked(),
                result.attempted(),
                result.storageCallsSucceeded(),
                result.retryRequired(),
                result.errors()
        );
        if(result.retryRequired() > 0 || result.errors() > 0){
            throw new IllegalStateException("Some upload cleanup attempts failed; check the logs");
        }
    }

}
