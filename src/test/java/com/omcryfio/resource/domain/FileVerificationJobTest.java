package com.omcryfio.resource.domain;

import com.omcryfio.account.domain.Account;
import com.omcryfio.resource.domain.enums.VerificationJobStatus;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class FileVerificationJobTest {

    private static final Instant NOW = Instant.parse("2030-01-01T00:00:00Z");
    private static final Duration CLAIM = Duration.ofMinutes(2);

    @Test
    void requiresAVersionThatIsBeingVerified() {
        assertThatThrownBy(() -> FileVerificationJob.create(version(), NOW))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void claimingIssuesATokenAndCountsTheAttempt() {
        FileVerificationJob job = job();

        UUID token = job.claim(NOW, CLAIM);

        assertThat(job.getStatus()).isEqualTo(VerificationJobStatus.IN_PROGRESS);
        assertThat(job.getClaimExpiresAt()).isEqualTo(NOW.plus(CLAIM));
        assertThat(job.getAttemptCount()).isEqualTo(1);
        assertThat(job.isCurrentClaim(token, NOW)).isTrue();
        assertThat(job.isCurrentClaim(UUID.randomUUID(), NOW)).isFalse();
        assertThat(job.isCurrentClaim(null, NOW)).isFalse();
    }

    @Test
    void cannotBeClaimedAgainUntilTheClaimExpires() {
        FileVerificationJob job = job();
        UUID first = job.claim(NOW, CLAIM);

        assertThatThrownBy(() -> job.claim(NOW.plus(CLAIM).minusMillis(1), CLAIM))
                .isInstanceOf(IllegalStateException.class);
        UUID second = job.claim(NOW.plus(CLAIM), CLAIM);

        assertThat(second).isNotEqualTo(first);
        assertThat(job.getAttemptCount()).isEqualTo(2);
        assertThat(job.isCurrentClaim(first, NOW.plus(CLAIM))).isFalse();
    }

    @Test
    void rejectsANonPositiveClaimDuration() {
        assertThatThrownBy(() -> job().claim(NOW, Duration.ZERO)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> job().claim(NOW, Duration.ofSeconds(-1)))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void retryReleasesTheClaimAndDelaysTheNextOne() {
        FileVerificationJob job = job();
        UUID token = job.claim(NOW, CLAIM);
        Duration delay = Duration.ofMinutes(1);

        job.scheduleRetry(token, NOW, delay);

        assertThat(job.getStatus()).isEqualTo(VerificationJobStatus.PENDING);
        assertThat(job.getClaimToken()).isNull();
        assertThat(job.isCurrentClaim(token, NOW)).isFalse();
        assertThatThrownBy(() -> job.claim(NOW.plus(delay).minusMillis(1), CLAIM))
                .isInstanceOf(IllegalStateException.class);
        job.claim(NOW.plus(delay), CLAIM);
    }

    @Test
    void onlyTheClaimHolderCanFinishTheJob() {
        FileVerificationJob job = job();
        job.claim(NOW, CLAIM);
        UUID stranger = UUID.randomUUID();

        assertThatThrownBy(() -> job.completeSuccessfully(stranger, NOW)).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> job.failVerification(stranger, NOW)).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> job.scheduleRetry(stranger, NOW, CLAIM)).isInstanceOf(IllegalStateException.class);
        assertThat(job.getStatus()).isEqualTo(VerificationJobStatus.IN_PROGRESS);
    }

    @Test
    void finishedJobCannotBeClaimedAgain() {
        FileVerificationJob completed = job();
        completed.completeSuccessfully(completed.claim(NOW, CLAIM), NOW);
        FileVerificationJob failed = job();
        failed.failVerification(failed.claim(NOW, CLAIM), NOW);

        assertThat(completed.getStatus()).isEqualTo(VerificationJobStatus.COMPLETED);
        assertThat(failed.getStatus()).isEqualTo(VerificationJobStatus.FAILED);
        assertThatThrownBy(() -> completed.claim(NOW.plus(CLAIM), CLAIM)).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> failed.claim(NOW.plus(CLAIM), CLAIM)).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void suspensionCancelsAWaitingOrClaimedJobAndMakesItsClaimStale() {
        FileVerificationJob waiting = job();
        FileVerificationJob claimed = job();
        UUID token = claimed.claim(NOW, CLAIM);

        waiting.cancelForSuspension(NOW);
        claimed.cancelForSuspension(NOW);

        assertThat(waiting.getStatus()).isEqualTo(VerificationJobStatus.FAILED);
        assertThat(claimed.getStatus()).isEqualTo(VerificationJobStatus.FAILED);
        assertThat(claimed.getClaimToken()).isNull();
        assertThat(claimed.getClaimExpiresAt()).isNull();
        assertThat(claimed.isCurrentClaim(token, NOW)).isFalse();
        assertThatThrownBy(() -> claimed.cancelForSuspension(NOW)).isInstanceOf(IllegalStateException.class);
    }

    private static FileVerificationJob job() {
        FileVersion version = version();
        version.startVerification("etag");
        return FileVerificationJob.create(version, NOW);
    }

    private static FileVersion version() {
        Account owner = Account.createPending("owner@example.com");
        Resource file = Resource.createFile(owner, owner, null, "report.pdf", "pdf");
        return FileVersion.createPending(file, 1, "objects/key", NOW, 10, 20, new byte[32], 1, owner);
    }
}
