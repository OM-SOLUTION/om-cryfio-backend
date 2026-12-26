package com.omcryfio.resource.domain;

import com.omcryfio.resource.domain.enums.FileVersionStatus;
import com.omcryfio.resource.domain.enums.VerificationJobStatus;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Duration;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

@Getter
@Entity
@Table(name = "file_verification_jobs")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class FileVerificationJob {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "file_version_id", nullable = false, unique = true)
    private FileVersion fileVersion;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private VerificationJobStatus status;

    @Column(name = "attempt_count", nullable = false)
    private int attemptCount;

    @Column(name = "next_attempt_at", nullable = false)
    private Instant nextAttemptAt;

    @Column(name = "claim_token")
    private UUID claimToken;

    @Column(name = "claim_expires_at")
    private Instant claimExpiresAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Version
    @Column(name = "lock_version", nullable = false)
    private long lockVersion;

    private FileVerificationJob(FileVersion fileVersion, Instant now) {
        this.fileVersion = Objects.requireNonNull(fileVersion, "File version is required");

        if (fileVersion.getStatus() != FileVersionStatus.VERIFYING) {
            throw new IllegalStateException("File version must be verifying");
        }

        Instant creationTime = Objects.requireNonNull(now, "Creation time is required");

        this.status = VerificationJobStatus.PENDING;
        this.nextAttemptAt = creationTime;
        this.createdAt = creationTime;
        this.updatedAt = creationTime;
    }

    public static FileVerificationJob create(
            FileVersion fileVersion,
            Instant now
    ) {
        return new FileVerificationJob(fileVersion, now);
    }

    public UUID claim(Instant now, Duration claimDuration) {
        Objects.requireNonNull(now, "Claim time is required");
        Objects.requireNonNull(claimDuration, "Claim duration is required");

        if (claimDuration.isZero() || claimDuration.isNegative()) {
            throw new IllegalArgumentException("Claim duration must be positive");
        }

        boolean pendingAndDue = status == VerificationJobStatus.PENDING && !nextAttemptAt.isAfter(now);

        boolean previousClaimExpired =
                status == VerificationJobStatus.IN_PROGRESS
                        && claimExpiresAt != null
                        && !claimExpiresAt.isAfter(now);

        if (!pendingAndDue && !previousClaimExpired) {
            throw new IllegalStateException("Verification job is not due");
        }

        this.status = VerificationJobStatus.IN_PROGRESS;
        this.claimToken = UUID.randomUUID();
        this.claimExpiresAt = now.plus(claimDuration);
        this.attemptCount++;
        this.updatedAt = now;

        return this.claimToken;
    }

    public boolean isCurrentClaim(UUID token, Instant now) {
        Objects.requireNonNull(now, "Current time is required");

        return status == VerificationJobStatus.IN_PROGRESS
                && token != null
                && token.equals(claimToken);
    }

    public void scheduleRetry(UUID token, Instant now, Duration retryDelay) {
        Objects.requireNonNull(now, "Current time is required");
        Objects.requireNonNull(retryDelay, "Retry delay is required");

        if (retryDelay.isNegative() || retryDelay.isZero()) {
            throw new IllegalArgumentException("Retry delay must be positive");
        }

        if (!isCurrentClaim(token, now)) {
            throw new IllegalStateException("Verification claim is no longer valid");
        }

        this.status = VerificationJobStatus.PENDING;
        this.nextAttemptAt = now.plus(retryDelay);
        this.claimToken = null;
        this.claimExpiresAt = null;
        this.updatedAt = now;
    }

    public void completeSuccessfully(UUID token, Instant now) {
        finishClaim(token, now, VerificationJobStatus.COMPLETED);
    }

    public void failVerification(UUID token, Instant now) {
        finishClaim(token, now, VerificationJobStatus.FAILED);
    }

    public void cancelForSuspension(Instant now) {
        if (this.status != VerificationJobStatus.PENDING && this.status != VerificationJobStatus.IN_PROGRESS) {
            throw new IllegalStateException("Verification job is not in progress");
        }
        this.status = VerificationJobStatus.FAILED;
        this.claimToken = null;
        this.claimExpiresAt = null;
        this.updatedAt = Objects.requireNonNull(now, "Cancellation time is required");
    }

    private void finishClaim(
            UUID token,
            Instant now,
            VerificationJobStatus finalStatus
    ) {
        Objects.requireNonNull(now, "Current time is required");

        if (!isCurrentClaim(token, now)) {
            throw new IllegalStateException("Verification claim is no longer valid");
        }

        this.status = finalStatus;
        this.claimToken = null;
        this.claimExpiresAt = null;
        this.updatedAt = now;
    }
}
