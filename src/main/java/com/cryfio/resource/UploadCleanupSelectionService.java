package com.cryfio.resource;


import com.cryfio.resource.domain.FileVersion;
import com.cryfio.resource.domain.FileVersionStatus;
import com.cryfio.resource.repository.FileVersionRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class UploadCleanupSelectionService {
    private static final Duration INACTIVITY_GRACE = Duration.ofMinutes(30);
    private final FileVersionRepository fileVersionRepository;

    @Transactional(readOnly = true)
    public List<UUID> findCandidates(int batchSize){
        if(batchSize < 1 || batchSize > 1000){
            throw new IllegalArgumentException("Batch size must be between 1 and 1000");
        }
        Instant cutoff = Instant.now().minus(INACTIVITY_GRACE);
        return fileVersionRepository.findCleanupCandidates(
                FileVersionStatus.PENDING_UPLOAD,
                cutoff,
                PageRequest.of(0, batchSize)
        );
    }

    @Transactional
    public boolean markForCleanup(UUID versionId){
        FileVersion fileVersion = fileVersionRepository.findForCleanup(versionId)
                .orElse(null);
        if(fileVersion == null || fileVersion.getStatus() != FileVersionStatus.PENDING_UPLOAD){
            return false;
        }
        // Recheck after acquiring the lock: a heartbeat or completion
        // may have happened since the candidate list was read.
        Instant cutoff = Instant.now().minus(INACTIVITY_GRACE);
        if(
                fileVersion.getUploadUrlExpiresAt().isAfter(cutoff) ||
                fileVersion.getLastClientActivityAt().isAfter(cutoff)
        ){
            return false;
        }
        fileVersion.markForCleanup();
        return false;
    }
}
