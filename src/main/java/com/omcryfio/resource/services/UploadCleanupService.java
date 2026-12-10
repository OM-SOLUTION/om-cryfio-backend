package com.omcryfio.resource.services;

import com.omcryfio.resource.domain.FileVersion;
import com.omcryfio.resource.domain.enums.FileVersionStatus;
import com.omcryfio.resource.repository.FileVersionRepository;
import com.omcryfio.storage.AzureBlobStorageService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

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
    private final AzureBlobStorageService azureBlobStorageService;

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

        if (
            fileVersion == null ||
            fileVersion.getStatus() != FileVersionStatus.CLEANUP_PENDING ||
            !fileVersion.isUploadUrlExpiryTracked()
        ) {
            return false;
        }

        Instant lastAttemptAt = fileVersion.getLastCleanupAttemptAt();

        if (lastAttemptAt != null && lastAttemptAt.isAfter(retryBefore)) {
            return false;
        }

        if(fileVersion.getUploadUrlExpiresAt().isAfter(Instant.now())){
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


        String blobName = fileVersion.getStorageObjectKey();
        try {
            azureBlobStorageService.deleteBlob(blobName);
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