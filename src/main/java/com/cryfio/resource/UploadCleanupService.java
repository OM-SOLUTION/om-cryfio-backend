package com.cryfio.resource;


import com.cryfio.resource.domain.FileVersion;
import com.cryfio.resource.domain.FileVersionStatus;
import com.cryfio.resource.repository.FileVersionRepository;
import com.cryfio.storage.GarageUploadUrlService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import software.amazon.awssdk.services.s3.model.NoSuchUploadException;
import software.amazon.awssdk.services.s3.model.S3Exception;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class UploadCleanupService {
    private static final Duration INACTIVITY_GRACE = Duration.ofMinutes(30);
    private final FileVersionRepository fileVersionRepository;
    private final GarageUploadUrlService garageUploadUrlService;

    @Transactional(readOnly = true)
    public List<UUID> findCandidates(int batchSize) {
        if (batchSize < 1 || batchSize > 1000) {
            throw new IllegalArgumentException("Batch size must be between 1 and 1000");
        }
        Instant cutoff = Instant.now().minus(INACTIVITY_GRACE);
        return fileVersionRepository.findCleanupCandidates(
                FileVersionStatus.PENDING_UPLOAD,
                cutoff,
                PageRequest.of(0, batchSize)
        );
    }
    @Transactional(readOnly = true)
    public List<UUID> findPendingCleanups(int pageNumber,int batchSize){
        if(pageNumber < 0)
            throw new IllegalArgumentException("Page number cannot be negative");
        if(batchSize < 1 || batchSize > 1000)
            throw new IllegalArgumentException("Batch size must be between 1 and 1000");
        return fileVersionRepository.findPendingCleanups(
                FileVersionStatus.CLEANUP_PENDING,
                PageRequest.of(pageNumber,batchSize)
        );
    }

    @Transactional
    public boolean markForCleanup(UUID versionId) {
        FileVersion fileVersion = fileVersionRepository.findForCleanup(versionId)
                .orElse(null);
        if (
            fileVersion == null ||
            fileVersion.getStatus() != FileVersionStatus.PENDING_UPLOAD ||
            !fileVersion.isUploadUrlExpiryTracked()

        ) {
            return false;
        }
        // Recheck after acquiring the lock: a heartbeat or completion
        // may have happened since the candidate list was read.
        Instant cutoff = Instant.now().minus(INACTIVITY_GRACE);
        if (
                fileVersion.getUploadUrlExpiresAt().isAfter(cutoff) ||
                        fileVersion.getLastClientActivityAt().isAfter(cutoff)
        ) {
            return false;
        }
        fileVersion.markForCleanup();
        return true;
    }

    @Transactional(propagation = Propagation.NEVER)
    public CleanupAttemptResult cleanupStorageOnce(UUID versionId) {
        FileVersion fileVersion = fileVersionRepository.findById(versionId)
                .orElse(null);
        if (
            fileVersion == null ||
            fileVersion.getStatus() != FileVersionStatus.CLEANUP_PENDING ||
            !fileVersion.isUploadUrlExpiryTracked()
        ) {
            return CleanupAttemptResult.NOT_ELIGIBLE;
        }
        String temporaryObjectKey = fileVersion.getStorageObjectKey();
        String multipartUploadId = fileVersion.getMultipartUploadId();
        try {
            if (multipartUploadId != null) {
                abortMultipleUploadIdPresent(temporaryObjectKey, multipartUploadId);
            }
            garageUploadUrlService.deleteObject(temporaryObjectKey);
            // A previous completion attempt may have created this copy
            // before its database transaction failed.
            String verificationObjectKey = "objects/verified/" + versionId;
            garageUploadUrlService.deleteObject(verificationObjectKey);

            return CleanupAttemptResult.STORAGE_CALL_SUCCEEDED;
        } catch (RuntimeException exception) {
            log.warn("Storage cleanup attempt failed for upload {}", versionId, exception);
            return CleanupAttemptResult.RETRY_REQUIRED;
        }
    }

    private void abortMultipleUploadIdPresent(String objectKey, String multipartUploadId) {
        try {
            garageUploadUrlService.abortMultipartUpload(objectKey, multipartUploadId);
        } catch (S3Exception exception) {
            String errorCode = exception.awsErrorDetails() == null ? null : exception.awsErrorDetails().errorCode();
            if (exception instanceof NoSuchUploadException || "NoSuchUpload".equals(errorCode)) {
                return;
            }
            throw exception;
        }
    }

    public enum CleanupAttemptResult {
        NOT_ELIGIBLE,
        STORAGE_CALL_SUCCEEDED,
        RETRY_REQUIRED
    }
}
