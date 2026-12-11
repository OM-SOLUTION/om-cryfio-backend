package com.omcryfio.resource.services;


import com.omcryfio.resource.domain.Resource;
import com.omcryfio.resource.domain.enums.FileVersionStatus;
import com.omcryfio.resource.repository.FileVersionRepository;
import com.omcryfio.resource.repository.ResourceRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;


import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class RecycleBinPurgeService {
    private static final List<FileVersionStatus> BLOCKED_STATUSES = List.of(
            FileVersionStatus.PENDING_UPLOAD,
            FileVersionStatus.VERIFYING,
            FileVersionStatus.CLEANUP_PENDING
    );

    private final ResourceRepository resourceRepository;
    private final FileVersionRepository fileVersionRepository;

    @Transactional(readOnly = true)
    public List<UUID> findCandidates(int batchSize) {
        if (batchSize < 1 || batchSize > 1000) {
            throw new IllegalArgumentException("Batch size must be between 1 and 1000");
        }
        Instant cutoff = Instant.now().minus(Resource.RECYCLE_BIN_RETENTION);
        return resourceRepository.findPurgeCondidates(
                cutoff,
                BLOCKED_STATUSES,
                PageRequest.of(0, batchSize)
        );
    }

    @Transactional
    public boolean markForPurge(UUID resourceId) {
        Resource resource = resourceRepository.findForPurge(resourceId)
                .orElse(null);
        if (
                resource == null ||
                        !resource.isInRecycleBin() ||
                        resource.getPurgeStartedAt() != null
        ) {
            return false;
        }

        Instant now = Instant.now();

        if (now.isBefore(resource.getDeletedAt().plus(Resource.RECYCLE_BIN_RETENTION))) {
            return false;
        }

        if (fileVersionRepository.existsByResource_IdAndStatusIn(resourceId, BLOCKED_STATUSES)) {
            return false;
        }

        resource.startPurge(now);
        return true;
    }

    @Transactional(readOnly = true)
    public List<UUID> findDuePurgeAttempts(int batchSize, Instant retryBefore) {
        if (batchSize < 1 || batchSize > 1000) {
            throw new IllegalArgumentException("Batch size must be between 1 and 1000");
        }
        if (retryBefore == null) {
            throw new IllegalArgumentException("Retry cutoff is required");
        }
        return resourceRepository.findDuePurgeAttempts(
                retryBefore,
                PageRequest.of(0, batchSize)
        );
    }

    @Transactional
    public boolean claimPurgeAttempt(UUID resourceId, Instant retryBefore) {
        if (retryBefore == null) {
            throw new IllegalArgumentException("Retry cutoff is required");
        }
        Resource resource = resourceRepository.findForPurge(resourceId)
                .orElse(null);
        if (
                resource == null ||
                        !resource.isInRecycleBin() ||
                        resource.getPurgeStartedAt() == null
        ) {
            return false;
        }
        Instant lastAttemptAt = resource.getPurgeLastAttemptAt();
        if (lastAttemptAt != null && lastAttemptAt.isAfter(retryBefore)) {
            return false;
        }
        if (fileVersionRepository.existsByResource_IdAndStatusIn(resourceId, BLOCKED_STATUSES)) {
            return false;
        }
        resource.recordPurgeAttempt(Instant.now());
        return true;
    }

    @Transactional(readOnly = true)
    public Optional<List<String>> findStorageKeysForPurge(UUID resourceId) {
        Resource resource = resourceRepository.findById(resourceId).orElse(null);

        if (resource == null || resource.getPurgeStartedAt() == null) {
            return Optional.empty();
        }

        if (fileVersionRepository.existsByResource_IdAndStatusIn(resourceId, BLOCKED_STATUSES)) {
            return Optional.empty();
        }

        List<String> storageKeys = fileVersionRepository.findStorageObjectKeysByResourceId(resourceId);

        return Optional.of(storageKeys);
    }

    @Transactional
    public boolean finishPurge(UUID resourceId) {
        Resource resource = resourceRepository.findForPurge(resourceId)
                .orElse(null);
        if (
                resource == null ||
                        !resource.isInRecycleBin() ||
                        resource.getPurgeStartedAt() == null
        ) {
            return false;
        }

        if (fileVersionRepository.existsByResource_IdAndStatusIn(resourceId, BLOCKED_STATUSES)) {
            return false;
        }
        resourceRepository.delete(resource);
        return true;
    }
}
