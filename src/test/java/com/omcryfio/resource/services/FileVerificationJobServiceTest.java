package com.omcryfio.resource.services;

import com.omcryfio.resource.domain.FileVerificationJob;
import com.omcryfio.resource.domain.FileVersion;
import com.omcryfio.resource.domain.enums.FileVersionStatus;
import com.omcryfio.resource.domain.enums.VerificationJobStatus;
import com.omcryfio.resource.repository.FileVerificationJobRepository;
import com.omcryfio.resource.repository.FileVersionRepository;
import com.omcryfio.resource.services.FileVerificationJobService.ClaimedVerificationJob;
import com.omcryfio.resource.services.FileVerificationJobService.VerificationResult;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import static com.omcryfio.resource.services.UploadFixtures.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class FileVerificationJobServiceTest {

    private static final long GIB = 1024L * 1024 * 1024;

    private final FileVerificationJobRepository jobs = mock(FileVerificationJobRepository.class);
    private final FileVersionRepository versions = mock(FileVersionRepository.class);
    private final FileVerificationJobService service = new FileVerificationJobService(jobs, versions);

    private FileVersion version;
    private FileVerificationJob job;

    @ParameterizedTest
    @ValueSource(ints = {0, 1001})
    void theBatchSizeIsBounded(int batchSize) {
        assertThatThrownBy(() -> service.findDueJobs(batchSize)).isInstanceOf(IllegalArgumentException.class);
    }

    // A claim lasts 90 seconds plus one minute for every started GiB.
    @ParameterizedTest
    @CsvSource({"20, 150", "1073741824, 150", "1073741825, 210"})
    void claimLastsLongerForBiggerFiles(long size, long seconds) {
        newJob(size);
        Instant before = Instant.now();

        ClaimedVerificationJob claim = service.claimJob(job.getId()).orElseThrow();

        assertThat(claim.claimExpiresAt()).isBetween(before.plusSeconds(seconds), Instant.now().plusSeconds(seconds));
        assertThat(claim.expectedETag()).isEqualTo("etag");
        assertThat(claim.blobName()).isEqualTo("objects/blob");
        assertThat(claim.expectedSizeBytes()).isEqualTo(size);
    }

    @Test
    void aClaimedJobCannotBeClaimedAgain() {
        newJob(20);
        service.claimJob(job.getId());

        assertThat(service.claimJob(job.getId())).isEmpty();
        assertThat(service.claimJob(UUID.randomUUID())).isEmpty();
    }

    @Test
    void aVersionNoLongerVerifyingIsNotClaimed() {
        newJob(20);
        version.markVerificationFailed();

        assertThat(service.claimJob(job.getId())).isEmpty();
        assertThat(job.getStatus()).isEqualTo(VerificationJobStatus.PENDING);
    }

    @Test
    void anExpiredClaimGetsOneMoreAttemptThenFails() {
        newJob(20);
        expiredClaim();
        assertThat(service.claimJob(job.getId())).isPresent();

        newJob(20);
        expiredClaim();
        expiredClaim();

        assertThat(service.claimJob(job.getId())).isEmpty();
        assertThat(job.getStatus()).isEqualTo(VerificationJobStatus.FAILED);
        assertThat(version.getStatus()).isEqualTo(FileVersionStatus.CLEANUP_PENDING);
    }

    @Test
    void onlyTheCurrentClaimCanScheduleARetry() {
        newJob(20);
        UUID claim = claim();

        assertThat(service.scheduleRetry(job.getId(), UUID.randomUUID())).isFalse();
        assertThat(service.scheduleRetry(job.getId(), claim)).isTrue();
        assertThat(job.getStatus()).isEqualTo(VerificationJobStatus.PENDING);
        assertThat(job.getNextAttemptAt()).isAfter(Instant.now().plusSeconds(50));
    }

    @Test
    void aMatchingResultActivatesTheFile() {
        newJob(20);

        assertThat(service.applyResult(job.getId(), claim(), "etag", 20, SHA256))
                .isEqualTo(VerificationResult.VERIFIED);
        assertThat(version.getStatus()).isEqualTo(FileVersionStatus.ACTIVE);
        assertThat(job.getStatus()).isEqualTo(VerificationJobStatus.COMPLETED);
    }

    @ParameterizedTest
    @CsvSource({"other-etag, 20, 0", "etag, 19, 0", "etag, 20, 1"})
    void anyMismatchSendsTheFileToCleanup(String etag, long size, byte firstHashByte) {
        newJob(20);
        byte[] hash = new byte[32];
        hash[0] = firstHashByte;

        assertThat(service.applyResult(job.getId(), claim(), etag, size, hash))
                .isEqualTo(VerificationResult.INTEGRITY_MISMATCH);
        assertThat(version.getStatus()).isEqualTo(FileVersionStatus.CLEANUP_PENDING);
        assertThat(job.getStatus()).isEqualTo(VerificationJobStatus.FAILED);
    }

    @Test
    void anOutdatedResultChangesNothing() {
        newJob(20);
        claim();

        assertThat(service.applyResult(job.getId(), UUID.randomUUID(), "etag", 20, SHA256))
                .isEqualTo(VerificationResult.STALE_CLAIM);
        assertThat(service.applyUnavailableResult(job.getId(), UUID.randomUUID()))
                .isEqualTo(VerificationResult.STALE_CLAIM);
        assertThat(version.getStatus()).isEqualTo(FileVersionStatus.VERIFYING);
    }

    @Test
    void reportsAMissingJobFileOrState() {
        assertThat(service.applyResult(UUID.randomUUID(), UUID.randomUUID(), "etag", 20, SHA256))
                .isEqualTo(VerificationResult.JOB_NOT_FOUND);

        newJob(20);
        UUID claim = claim();
        version.markVerificationFailed();
        assertThat(service.applyResult(job.getId(), claim, "etag", 20, SHA256))
                .isEqualTo(VerificationResult.FILE_NOT_VERIFYING);

        when(versions.findForVerificationResult(version.getId())).thenReturn(Optional.empty());
        assertThat(service.applyResult(job.getId(), claim, "etag", 20, SHA256))
                .isEqualTo(VerificationResult.FILE_NOT_FOUND);
    }

    @Test
    void anUnavailableBlobFailsTheVerification() {
        newJob(20);

        assertThat(service.applyUnavailableResult(job.getId(), claim()))
                .isEqualTo(VerificationResult.BLOB_UNAVAILABLE);
        assertThat(version.getStatus()).isEqualTo(FileVersionStatus.CLEANUP_PENDING);
    }

    @Test
    void aResultWithoutAnEtagOrFullHashIsRejected() {
        assertThatThrownBy(() -> service.applyResult(UUID.randomUUID(), UUID.randomUUID(), " ", 20, SHA256))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.applyResult(UUID.randomUUID(), UUID.randomUUID(), "etag", 20, new byte[31]))
                .isInstanceOf(IllegalArgumentException.class);
    }

    private void newJob(long size) {
        version = verifyingVersion(size);
        job = withId(FileVerificationJob.create(version, Instant.now().minus(Duration.ofHours(1))));
        when(jobs.findForUpdate(job.getId())).thenReturn(Optional.of(job));
        when(versions.findForVerificationResult(version.getId())).thenReturn(Optional.of(version));
    }

    private UUID claim() {
        return job.claim(Instant.now(), Duration.ofMinutes(5));
    }

    private void expiredClaim() {
        Instant claimedAt = job.getClaimExpiresAt() == null
                ? Instant.now().minus(Duration.ofMinutes(30))
                : job.getClaimExpiresAt();
        job.claim(claimedAt, Duration.ofSeconds(1));
    }
}
