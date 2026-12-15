package com.omcryfio.resource.services;

import com.omcryfio.account.domain.Account;
import com.omcryfio.resource.domain.FileVersion;
import com.omcryfio.resource.domain.Resource;
import com.omcryfio.resource.domain.enums.FileVersionStatus;
import com.omcryfio.resource.repository.FileVersionRepository;
import com.omcryfio.storage.AzureBlobStorageService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** Cleanup of abandoned and failed uploads, and the batch that drives it. */
class UploadCleanupTest {

    private final FileVersionRepository versions = mock(FileVersionRepository.class);
    private final AzureBlobStorageService storage = mock(AzureBlobStorageService.class);
    private final UploadCleanupService cleanup = new UploadCleanupService(versions, storage);
    private final UploadCleanupBatchService batch = new UploadCleanupBatchService(cleanup);

    @ParameterizedTest
    @ValueSource(ints = {0, 1001})
    void batchSizesAreBounded(int size) {
        assertThatThrownBy(() -> cleanup.findCandidates(size)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> cleanup.findDueCleanupAttempts(size, Instant.now()))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> batch.runOnce(size)).isInstanceOf(IllegalArgumentException.class);
    }

    // Minutes since the upload link expired and since the client was last seen.
    @ParameterizedTest
    @CsvSource({"31, 31, true", "29, 31, false", "31, 29, false"})
    void abandonsAnUploadOnlyAfterThirtyQuietMinutes(long sinceExpiry, long sinceActivity, boolean marked) {
        FileVersion version = version(sinceExpiry, sinceActivity);

        assertThat(cleanup.markForCleanup(version.getId())).isEqualTo(marked);
        assertThat(version.getStatus()).isEqualTo(
                marked ? FileVersionStatus.CLEANUP_PENDING : FileVersionStatus.PENDING_UPLOAD);
    }

    @Test
    void waitsForTheUploadLinkToExpireBeforeDeleting() {
        FileVersion version = version(-5, 60);
        version.markForCleanup();

        assertThat(cleanup.claimCleanupAttempt(version.getId(), Instant.now())).isFalse();
        assertThat(version.getLastCleanupAttemptAt()).isNull();
    }

    @Test
    void aRecentAttemptIsNotRepeated() {
        FileVersion version = version(60, 60);
        version.markForCleanup();
        Instant retryBefore = Instant.now().minus(Duration.ofMinutes(10));

        assertThat(cleanup.claimCleanupAttempt(version.getId(), retryBefore)).isTrue();
        assertThat(cleanup.claimCleanupAttempt(version.getId(), retryBefore)).isFalse();
    }

    @Test
    void aPendingUploadIsNeverDeleted() {
        FileVersion version = version(60, 60);

        assertThat(cleanup.claimCleanupAttempt(version.getId(), Instant.now())).isFalse();
        assertThat(cleanup.cleanupStorageOnce(version.getId()))
                .isEqualTo(UploadCleanupService.CleanupAttemptResult.NOT_ELIGIBLE);
        assertThat(cleanup.finishCleanup(version.getId())).isFalse();
        verifyNoInteractions(storage);
    }

    @Test
    void theBatchDeletesTheBlobAndMarksTheUploadCleaned() {
        FileVersion version = version(60, 60);
        candidates(version);

        var result = batch.runOnce(10);

        assertThat(result).isEqualTo(new UploadCleanupBatchService.CleanupBatchResult(1, 1, 1, 0, 0));
        assertThat(version.getStatus()).isEqualTo(FileVersionStatus.CLEANED);
        verify(storage).deleteBlob("objects/blob");
    }

    @Test
    void aStorageFailureLeavesTheUploadForARetry() {
        FileVersion version = version(60, 60);
        candidates(version);
        doThrow(new IllegalStateException("storage down")).when(storage).deleteBlob("objects/blob");

        var result = batch.runOnce(10);

        assertThat(result).isEqualTo(new UploadCleanupBatchService.CleanupBatchResult(1, 1, 0, 1, 0));
        assertThat(version.getStatus()).isEqualTo(FileVersionStatus.CLEANUP_PENDING);
    }

    @Test
    void errorsAreCountedWithoutStoppingTheBatch() {
        UUID broken = UUID.randomUUID();
        when(versions.findCleanupCandidates(any(), any(), any())).thenReturn(List.of(broken));
        when(versions.findDueCleanupAttempts(any(), any(), any())).thenReturn(List.of(broken));
        when(versions.findForCleanup(broken)).thenThrow(new IllegalStateException("locked"));

        assertThat(batch.runOnce(10))
                .isEqualTo(new UploadCleanupBatchService.CleanupBatchResult(0, 0, 0, 0, 2));
    }

    private FileVersion version(long minutesSinceExpiry, long minutesSinceActivity) {
        Account owner = Account.createPending("owner@example.com");
        Resource file = Resource.createFile(owner, owner, null, "report.pdf", "pdf");
        FileVersion version = FileVersion.createPending(file, 1, "objects/blob",
                Instant.now().minus(Duration.ofMinutes(minutesSinceExpiry)), 10, 20, new byte[32], 1, owner);
        ReflectionTestUtils.setField(version, "id", UUID.randomUUID());
        ReflectionTestUtils.setField(version, "lastClientActivityAt",
                Instant.now().minus(Duration.ofMinutes(minutesSinceActivity)));
        when(versions.findForCleanup(version.getId())).thenReturn(Optional.of(version));
        when(versions.findById(version.getId())).thenReturn(Optional.of(version));
        return version;
    }

    private void candidates(FileVersion version) {
        when(versions.findCleanupCandidates(any(), any(), any())).thenReturn(List.of(version.getId()));
        when(versions.findDueCleanupAttempts(any(), any(), any())).thenReturn(List.of(version.getId()));
    }
}
