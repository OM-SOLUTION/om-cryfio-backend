package com.cryfio.resource.services;

import com.cryfio.resource.domain.FileVersion;
import com.cryfio.resource.domain.enums.FileVersionStatus;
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
import java.util.Optional;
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
        validateBatchSize(batchSize);

        Instant cutoff = Instant.now().minus(INACTIVITY_GRACE);

        return fileVersionRepository.findCleanupCandidates(
                FileVersionStatus.PENDING_UPLOAD,
                cutoff,
                PageRequest.of(0, batchSize)
        );
    }

    @Transactional(readOnly = true)
    public List<UUID> findPendingCleanups(int pageNumber, int batchSize) {
        if (pageNumber < 0) {
            throw new IllegalArgumentException("Page number cannot be negative");
        }

        validateBatchSize(batchSize);

        return fileVersionRepository.findPendingCleanups(
                FileVersionStatus.CLEANUP_PENDING,
                PageRequest.of(pageNumber, batchSize)
        );
    }

    @Transactional
    public boolean markForCleanup(UUID versionId) {
        FileVersion fileVersion = fileVersionRepository.findForCleanup(versionId)
                .orElse(null);

        if (fileVersion == null
                || fileVersion.getStatus() != FileVersionStatus.PENDING_UPLOAD
                || !fileVersion.isUploadUrlExpiryTracked()) {
            return false;
        }

        Instant cutoff = Instant.now().minus(INACTIVITY_GRACE);

        if (fileVersion.getUploadUrlExpiresAt().isAfter(cutoff)
                || fileVersion.getLastClientActivityAt().isAfter(cutoff)) {
            return false;
        }


        String multipartUploadId = fileVersion.getMultipartUploadId();

        if (multipartUploadId != null) {
            Optional<Instant> latestPartTime;

            try {
                latestPartTime = garageUploadUrlService.findLatestCompletedPartTime(
                        fileVersion.getStorageObjectKey(),
                        multipartUploadId
                );
            } catch (S3Exception exception) {
                if (!isNoSuchUpload(exception)) {
                    throw exception;
                }

                // The multipart upload was already completed or aborted.
                latestPartTime = Optional.empty();
            }

            if (latestPartTime.isPresent()
                    && latestPartTime.get().isAfter(cutoff)) {
                fileVersion.recordClientActivity(latestPartTime.get());
                return false;
            }
        }

        fileVersion.markForCleanup();
        return true;
    }

    @Transactional(readOnly = true)
    public List<UUID> findDueCleanupAttempts(int batchSize, Instant retryBefore) {
        validateBatchSize(batchSize);

        if (retryBefore == null) {
            throw new IllegalArgumentException("Retry cutoff is required");
        }

        return fileVersionRepository.findDueCleanupAttempts(
                FileVersionStatus.CLEANUP_PENDING,
                retryBefore,
                PageRequest.of(0, batchSize)
        );
    }

    @Transactional
    public boolean claimCleanupAttempt(UUID versionId, Instant retryBefore) {
        if (retryBefore == null) {
            throw new IllegalArgumentException("Retry cutoff is required");
        }

        FileVersion fileVersion = fileVersionRepository.findForCleanup(versionId)
                .orElse(null);

        if (fileVersion == null
                || fileVersion.getStatus() != FileVersionStatus.CLEANUP_PENDING
                || !fileVersion.isUploadUrlExpiryTracked()) {
            return false;
        }

        Instant lastAttemptAt = fileVersion.getLastCleanupAttemptAt();

        if (lastAttemptAt != null && lastAttemptAt.isAfter(retryBefore)) {
            return false;
        }


        fileVersion.recordCleanupAttempt(Instant.now());
        return true;
    }

    @Transactional(propagation = Propagation.NEVER)
    public CleanupAttemptResult cleanupStorageOnce(UUID versionId) {
        FileVersion fileVersion = fileVersionRepository.findById(versionId)
                .orElse(null);

        if (fileVersion == null
                || fileVersion.getStatus() != FileVersionStatus.CLEANUP_PENDING
                || !fileVersion.isUploadUrlExpiryTracked()) {
            return CleanupAttemptResult.NOT_ELIGIBLE;
        }


        String temporaryObjectKey = fileVersion.getStorageObjectKey();
        String multipartUploadId = fileVersion.getMultipartUploadId();

        try {
            if (multipartUploadId != null) {
                abortMultipartIfPresent(temporaryObjectKey, multipartUploadId);
            }

            garageUploadUrlService.deleteObject(temporaryObjectKey);

            // A previous completion attempt may have created this copy.
            garageUploadUrlService.deleteObject("objects/verified/" + versionId);

            return CleanupAttemptResult.STORAGE_CALL_SUCCEEDED;
        } catch (RuntimeException exception) {
            log.warn("Storage cleanup failed for upload {}", versionId, exception);
            return CleanupAttemptResult.RETRY_REQUIRED;
        }
    }

    @Transactional
    public boolean finishCleanup(UUID versionId) {
        FileVersion fileVersion = fileVersionRepository.findForCleanup(versionId)
                .orElse(null);

        if (fileVersion == null || fileVersion.getStatus() != FileVersionStatus.CLEANUP_PENDING) {
            return false;
        }

        fileVersion.markCleaned();
        return true;
    }

    private void abortMultipartIfPresent(String objectKey, String multipartUploadId) {
        try {
            garageUploadUrlService.abortMultipartUpload(objectKey, multipartUploadId);
        } catch (S3Exception exception) {
            if (!isNoSuchUpload(exception)) {
                throw exception;
            }
        }
    }

    private boolean isNoSuchUpload(S3Exception exception) {
        String errorCode = exception.awsErrorDetails() == null ? null : exception.awsErrorDetails().errorCode();

        return exception instanceof NoSuchUploadException || "NoSuchUpload".equals(errorCode);
    }

    private void validateBatchSize(int batchSize) {
        if (batchSize < 1 || batchSize > 1000) {
            throw new IllegalArgumentException("Batch size must be between 1 and 1000");
        }
    }

    public enum CleanupAttemptResult {
        NOT_ELIGIBLE,
        STORAGE_CALL_SUCCEEDED,
        RETRY_REQUIRED
    }
}