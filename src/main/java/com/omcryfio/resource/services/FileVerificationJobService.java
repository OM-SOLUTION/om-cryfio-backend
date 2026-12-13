package com.omcryfio.resource.services;


import com.omcryfio.resource.domain.FileVerificationJob;
import com.omcryfio.resource.domain.FileVersion;
import com.omcryfio.resource.domain.enums.FileVersionStatus;
import com.omcryfio.resource.domain.enums.VerificationJobStatus;
import com.omcryfio.resource.repository.FileVerificationJobRepository;
import com.omcryfio.resource.repository.FileVersionRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.MessageDigest;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class FileVerificationJobService {
    private static final Duration BASE_CLAIM_DURATION = Duration.ofSeconds(90);
    private static final long BYTES_PER_EXTRA_MINUTE = 1024L*1024L*1024L;
    private static final Duration RETRY_DELAY = Duration.ofMinutes(1);
    private static final int MAX_VERIFICATION_ATTEMPTS = 2;

    private final FileVerificationJobRepository verificationJobRepository;
    private final FileVersionRepository fileVersionRepository;

    @Transactional(readOnly = true)
    public List<UUID> findDueJobs(int batchSize) {
        if (batchSize < 1 || batchSize > 1000) {
            throw new IllegalArgumentException("Batch size must be between 1 and 1000");
        }
        return verificationJobRepository.findDueJobs(
                Instant.now(),
                PageRequest.of(0, batchSize)
        );
    }

    @Transactional
    public Optional<ClaimedVerificationJob> claimJob(UUID jobId) {
        FileVerificationJob job = verificationJobRepository.findForUpdate(jobId)
                .orElse(null);
        if (job == null) {
            return Optional.empty();
        }
        Instant now = Instant.now();
        boolean pendingAndDue = job.getStatus() == VerificationJobStatus.PENDING
                && !job.getNextAttemptAt().isAfter(now);

        boolean previousClaimExpired = job.getStatus() == VerificationJobStatus.IN_PROGRESS
                && job.getClaimExpiresAt() != null
                && !job.getClaimExpiresAt().isAfter(now);

        if (!pendingAndDue && !previousClaimExpired) {
            return Optional.empty();
        }
        FileVersion fileVersion = job.getFileVersion();

        if (fileVersion.getStatus() != FileVersionStatus.VERIFYING) {
            return Optional.empty();
        }
        if (previousClaimExpired && job.getAttemptCount() >= MAX_VERIFICATION_ATTEMPTS) {
            job.failVerification(job.getClaimToken(), now);
            fileVersion.markVerificationFailed();
            return Optional.empty();
        }

        UUID claimToken = job.claim(now, ClaimDurationFor(fileVersion.getEncryptedSizeBytes()));
        return Optional.of(new ClaimedVerificationJob(
                job.getId(),
                fileVersion.getId(),
                fileVersion.getStorageObjectKey(),
                fileVersion.getVerificationEtag(),
                fileVersion.getEncryptedSizeBytes(),
                claimToken,
                job.getClaimExpiresAt()
        ));
    }

    @Transactional
    public boolean scheduleRetry(UUID jobId, UUID claimToken) {
        FileVerificationJob job = verificationJobRepository
                .findForUpdate(jobId)
                .orElse(null);
        if (job == null) {
            return false;
        }
        Instant now = Instant.now();
        if (!job.isCurrentClaim(claimToken, now)) {
            return false;
        }
        if (job.getFileVersion().getStatus() != FileVersionStatus.VERIFYING) {
            return false;
        }
        job.scheduleRetry(claimToken, now, RETRY_DELAY);
        return true;
    }

    @Transactional
    public VerificationResult applyResult(
            UUID jobId,
            UUID claimToken,
            String verifiedETag,
            long verifiedSizeBytes,
            byte[] calculatedSha256
    ) {
        if (
                verifiedETag == null ||
                        verifiedETag.isBlank() ||
                        calculatedSha256 == null ||
                        calculatedSha256.length != 32
        ) {
            throw new IllegalArgumentException("A blob ETag and a 32-byte SHA-256 are required");
        }

        FileVerificationJob job = verificationJobRepository.findForUpdate(jobId)
                .orElse(null);
        if (job == null) {
            return VerificationResult.JOB_NOT_FOUND;
        }
        FileVersion fileVersion = fileVersionRepository.findForVerificationResult(job.getFileVersion().getId())
                .orElse(null);

        if (fileVersion == null) {
            return VerificationResult.FILE_NOT_FOUND;
        }

        Instant now = Instant.now();

        if (!job.isCurrentClaim(claimToken, now)) {
            return VerificationResult.STALE_CLAIM;
        }

        if (fileVersion.getStatus() != FileVersionStatus.VERIFYING) {
            return VerificationResult.FILE_NOT_VERIFYING;
        }
        boolean eTagMatches = verifiedETag.equals(fileVersion.getVerificationEtag());

        boolean sizematches = verifiedSizeBytes == fileVersion.getEncryptedSizeBytes();

        boolean sha256Matches = MessageDigest.isEqual(
                fileVersion.getCiphertextSha256(),
                calculatedSha256
        );

        if (!eTagMatches || !sizematches || !sha256Matches) {
            job.failVerification(claimToken, now);
            fileVersion.markVerificationFailed();
            return VerificationResult.INTEGRITY_MISMATCH;
        }

        fileVersion.activateVerified(now);
        job.completeSuccessfully(claimToken, now);

        return VerificationResult.VERIFIED;
    }

    @Transactional
    public VerificationResult applyUnavailableResult(UUID jobId, UUID claimToken) {
        FileVerificationJob job = verificationJobRepository.findForUpdate(jobId)
                .orElse(null);
        if (job == null) {
            return VerificationResult.JOB_NOT_FOUND;
        }
        FileVersion fileVersion = fileVersionRepository.findForVerificationResult(job.getFileVersion().getId())
                .orElse(null);
        if (fileVersion == null) {
            return VerificationResult.FILE_NOT_FOUND;
        }
        Instant now = Instant.now();
        if (!job.isCurrentClaim(claimToken, now)) {
            return VerificationResult.STALE_CLAIM;
        }
        if (fileVersion.getStatus() != FileVersionStatus.VERIFYING) {
            return VerificationResult.FILE_NOT_VERIFYING;
        }
        job.failVerification(claimToken, now);
        fileVersion.markVerificationFailed();
        return VerificationResult.BLOB_UNAVAILABLE;
    }

    public record ClaimedVerificationJob(
            UUID jobId,
            UUID fileVersionId,
            String blobName,
            String expectedETag,
            long expectedSizeBytes,
            UUID claimToken,
            Instant claimExpiresAt
    ) {
    }

    private Duration ClaimDurationFor(long encryptedSizeBytes){
        long extraMinutes = ((encryptedSizeBytes - 1) / BYTES_PER_EXTRA_MINUTE) + 1;
        return  BASE_CLAIM_DURATION.plusMinutes(extraMinutes);
    }
    public enum VerificationResult {
        VERIFIED,
        INTEGRITY_MISMATCH,
        BLOB_UNAVAILABLE,
        STALE_CLAIM,
        FILE_NOT_VERIFYING,
        FILE_NOT_FOUND,
        JOB_NOT_FOUND
    }
}
