package com.omcryfio.resource.services;

import com.omcryfio.resource.RecycleBinController;
import com.omcryfio.storage.GarageUploadUrlService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class RecycleBinStoragePurgeService {
    private final RecycleBinPurgeService recycleBinPurgeService;
    private final GarageUploadUrlService garageUploadUrlService;

    @Transactional(propagation = Propagation.NEVER)
    public PurgeStorageResult deleteStoredObjects(UUID resourceId) {
        Optional<List<String>> storageKeys = recycleBinPurgeService
                .findStorageKeysForPurge(resourceId);
        if (storageKeys.isEmpty()) {
            return PurgeStorageResult.NOT_ELIGIBLE;
        }
        try {
            for (String storageKey : storageKeys.get()) {
                garageUploadUrlService.deleteObject(storageKey);
            }
            return PurgeStorageResult.STORAGE_CALLS_SUCCEEDED;
        } catch (RuntimeException exception) {
            log.warn(
                    "Storage deletion failed for resource {}",
                    resourceId,
                    exception
            );
            return PurgeStorageResult.RETRY_REQUIRED;
        }
    }


    public enum PurgeStorageResult {
        NOT_ELIGIBLE,
        STORAGE_CALLS_SUCCEEDED,
        RETRY_REQUIRED
    }
}
