package com.omcryfio.resource.services;

import com.omcryfio.account.domain.Account;
import com.omcryfio.resource.domain.Resource;
import com.omcryfio.resource.repository.FileVersionRepository;
import com.omcryfio.resource.repository.ResourceRepository;
import com.omcryfio.storage.AzureBlobStorageService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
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
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** The purge rules, the storage step and the batch that drives them. */
class RecycleBinPurgeTest {

    private final ResourceRepository resources = mock(ResourceRepository.class);
    private final FileVersionRepository versions = mock(FileVersionRepository.class);
    private final AzureBlobStorageService storage = mock(AzureBlobStorageService.class);
    private final RecycleBinPurgeService purge = new RecycleBinPurgeService(resources, versions);
    private final RecycleBinStoragePurgeService storagePurge = new RecycleBinStoragePurgeService(purge, storage);

    @ParameterizedTest
    @ValueSource(ints = {0, 1001})
    void batchSizesAreBounded(int size) {
        assertThatThrownBy(() -> purge.findCandidates(size)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> purge.findDuePurgeAttempts(size, Instant.now()))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new RecycleBinPurgeBatchService(purge, storagePurge).runOnce(size))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void marksOnlyFilesPastSevenDays() {
        Resource recent = binned(Duration.ofDays(6));
        Resource old = binned(Duration.ofDays(8));

        assertThat(purge.markForPurge(recent.getId())).isFalse();
        assertThat(purge.markForPurge(old.getId())).isTrue();
        assertThat(purge.markForPurge(old.getId())).isFalse();
        assertThat(purge.markForPurge(UUID.randomUUID())).isFalse();
        assertThat(recent.getPurgeStartedAt()).isNull();
    }

    @Test
    void anUnfinishedUploadBlocksEveryStep() {
        Resource file = binned(Duration.ofDays(8));
        when(versions.existsByResource_IdAndStatusIn(eq(file.getId()), anyList())).thenReturn(true);

        assertThat(purge.markForPurge(file.getId())).isFalse();
        file.startPurgeImmediately(Instant.now());
        assertThat(purge.claimPurgeAttempt(file.getId(), Instant.now())).isFalse();
        assertThat(purge.findStorageKeysForPurge(file.getId())).isEmpty();
        assertThat(purge.finishPurge(file.getId())).isFalse();
        verify(resources, never()).delete(any(Resource.class));
    }

    @Test
    void aRecentAttemptIsNotRepeated() {
        Resource file = purging();
        Instant retryBefore = Instant.now().minus(Duration.ofMinutes(10));

        assertThat(purge.claimPurgeAttempt(file.getId(), retryBefore)).isTrue();
        assertThat(purge.claimPurgeAttempt(file.getId(), retryBefore)).isFalse();
        assertThatThrownBy(() -> purge.claimPurgeAttempt(file.getId(), null))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void deletesEveryStoredObjectThenTheFile() {
        Resource file = purging();
        keys(file, "objects/a", "objects/b");

        assertThat(storagePurge.deleteStoredObjects(file.getId()))
                .isEqualTo(RecycleBinStoragePurgeService.PurgeStorageResult.STORAGE_CALLS_SUCCEEDED);
        assertThat(purge.finishPurge(file.getId())).isTrue();

        verify(storage).deleteBlob("objects/a");
        verify(storage).deleteBlob("objects/b");
        verify(resources).delete(file);
    }

    @Test
    void aFileNotBeingPurgedKeepsItsObjects() {
        Resource file = binned(Duration.ofDays(1));

        assertThat(storagePurge.deleteStoredObjects(file.getId()))
                .isEqualTo(RecycleBinStoragePurgeService.PurgeStorageResult.NOT_ELIGIBLE);
        assertThat(purge.finishPurge(file.getId())).isFalse();
        verifyNoInteractions(storage);
    }

    @Test
    void theBatchPurgesWhatIsDue() {
        Resource file = binned(Duration.ofDays(8));
        keys(file, "objects/a");
        when(resources.findPurgeCandidates(any(), anyList(), any())).thenReturn(List.of(file.getId()));
        due(file);

        var result = new RecycleBinPurgeBatchService(purge, storagePurge).runOnce(10);

        assertThat(result).isEqualTo(new RecycleBinPurgeBatchService.PurgeBatchResult(1, 1, 1, 0, 0));
        verify(resources).delete(file);
    }

    @Test
    void aStorageFailureKeepsTheFileForARetry() {
        Resource file = purging();
        keys(file, "objects/a");
        due(file);
        doThrow(new IllegalStateException("storage down")).when(storage).deleteBlob("objects/a");

        var result = new RecycleBinPurgeBatchService(purge, storagePurge).runOnce(10);

        assertThat(result).isEqualTo(new RecycleBinPurgeBatchService.PurgeBatchResult(0, 1, 0, 1, 0));
        verify(resources, never()).delete(any(Resource.class));
    }

    @Test
    void oneBrokenFileDoesNotStopTheBatch() {
        RecycleBinPurgeService rules = mock(RecycleBinPurgeService.class);
        UUID broken = UUID.randomUUID();
        UUID other = UUID.randomUUID();
        when(rules.findCandidates(10)).thenReturn(List.of(broken, other));
        when(rules.markForPurge(broken)).thenThrow(new IllegalStateException("locked"));
        when(rules.markForPurge(other)).thenReturn(true);
        when(rules.findDuePurgeAttempts(anyInt(), any())).thenReturn(List.of());

        var result = new RecycleBinPurgeBatchService(rules, storagePurge).runOnce(10);

        assertThat(result.marked()).isEqualTo(1);
        assertThat(result.errors()).isEqualTo(1);
    }

    private Resource binned(Duration age) {
        Account owner = Account.createPending("owner@example.com");
        Resource file = Resource.createFile(owner, owner, null, "report.pdf", "pdf");
        ReflectionTestUtils.setField(file, "id", UUID.randomUUID());
        file.moveToRecycleBin(Instant.now().minus(age));
        when(resources.findForPurge(file.getId())).thenReturn(Optional.of(file));
        when(resources.findById(file.getId())).thenReturn(Optional.of(file));
        return file;
    }

    private Resource purging() {
        Resource file = binned(Duration.ofDays(1));
        file.startPurgeImmediately(Instant.now());
        return file;
    }

    private void keys(Resource file, String... keys) {
        when(versions.findStorageObjectKeysByResourceId(file.getId())).thenReturn(List.of(keys));
    }

    private void due(Resource file) {
        when(resources.findDuePurgeAttempts(any(), any())).thenReturn(List.of(file.getId()));
    }
}
