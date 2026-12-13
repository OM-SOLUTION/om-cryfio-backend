package com.omcryfio.resource.services;

import com.omcryfio.account.domain.Account;
import com.omcryfio.common.exception.ApiException;
import com.omcryfio.common.exception.ErrorCode;
import com.omcryfio.resource.domain.FileVersion;
import com.omcryfio.resource.domain.Resource;
import com.omcryfio.resource.domain.enums.FileVersionStatus;
import com.omcryfio.resource.dto.RecycleBinFileResponse;
import com.omcryfio.resource.repository.FileVersionRepository;
import com.omcryfio.resource.repository.ResourceRepository;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.SliceImpl;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class RecycleBinServiceTest {

    private final ResourceRepository resources = mock(ResourceRepository.class);
    private final FileVersionRepository versions = mock(FileVersionRepository.class);
    private final RecycleBinService service = new RecycleBinService(resources, versions);
    private final Account owner = Account.createPending("owner@example.com");
    private final UUID accountId = UUID.randomUUID();

    @Test
    void movesAFinishedFileToTheBin() {
        Resource file = stored(file());
        active(file);

        service.moveFileToBin(accountId, file.getId());

        assertThat(file.isInRecycleBin()).isTrue();
        assertError(() -> service.moveFileToBin(accountId, file.getId()), ErrorCode.CONFLICT);
    }

    @Test
    void foldersUnfinishedAndForeignFilesCannotBeBinned() {
        Resource folder = stored(withId(Resource.createFolder(owner, null, "Docs")));
        Resource unfinished = stored(file());

        assertError(() -> service.moveFileToBin(accountId, folder.getId()), ErrorCode.INVALID_REQUEST);
        assertError(() -> service.moveFileToBin(accountId, unfinished.getId()), ErrorCode.RESOURCE_NOT_FOUND);
        assertError(() -> service.moveFileToBin(accountId, UUID.randomUUID()), ErrorCode.RESOURCE_NOT_FOUND);
        assertThat(unfinished.isInRecycleBin()).isFalse();
    }

    @Test
    void listsBinnedFiles() {
        Resource file = binned();
        when(resources.findRecycleBinFiles(accountId, PageRequest.of(0, 20)))
                .thenReturn(new SliceImpl<>(List.of(file)));

        List<RecycleBinFileResponse> files = service.listFiles(accountId, 0, 20).getContent();

        assertThat(files).singleElement().satisfies(item -> {
            assertThat(item.id()).isEqualTo(file.getId());
            assertThat(item.name()).isEqualTo("report.pdf");
            assertThat(item.parentFolderId()).isNull();
            assertThat(item.deletedAt()).isEqualTo(file.getDeletedAt());
        });
    }

    @ParameterizedTest
    @CsvSource({"-1, 10", "0, 0", "0, 101", "2147483647, 100"})
    void refusesAnInvalidPage(int page, int size) {
        assertError(() -> service.listFiles(accountId, page, size), ErrorCode.INVALID_REQUEST);
        verifyNoInteractions(resources);
    }

    @Test
    void restoresABinnedFile() {
        Resource file = binned();

        service.restoreFile(accountId, file.getId());

        assertThat(file.isInRecycleBin()).isFalse();
        assertError(() -> service.restoreFile(accountId, file.getId()), ErrorCode.RESOURCE_NOT_FOUND);
    }

    @Test
    void aFileBeingPurgedCannotBeRestored() {
        Resource file = binned();
        file.startPurgeImmediately(Instant.now());

        assertError(() -> service.restoreFile(accountId, file.getId()), ErrorCode.CONFLICT);
        assertThat(file.isInRecycleBin()).isTrue();
    }

    @Test
    void permanentDeletionStartsOnceAndOnlyFromTheBin() {
        Resource file = binned();

        service.requestPermanentDeletion(accountId, file.getId());
        Instant started = file.getPurgeStartedAt();
        service.requestPermanentDeletion(accountId, file.getId());

        assertThat(started).isNotNull();
        assertThat(file.getPurgeStartedAt()).isEqualTo(started);
        assertError(() -> service.requestPermanentDeletion(accountId, stored(file()).getId()),
                ErrorCode.RESOURCE_NOT_FOUND);
    }

    @Test
    void permanentDeletionWaitsForAnUnfinishedUpload() {
        Resource file = binned();
        when(versions.existsByResource_IdAndStatusIn(eq(file.getId()), anyList())).thenReturn(true);

        assertError(() -> service.requestPermanentDeletion(accountId, file.getId()), ErrorCode.CONFLICT);
        assertThat(file.getPurgeStartedAt()).isNull();
    }

    private Resource file() {
        return withId(Resource.createFile(owner, owner, null, "report.pdf", "pdf"));
    }

    private Resource stored(Resource resource) {
        when(resources.findOwnedForUpdate(resource.getId(), accountId)).thenReturn(Optional.of(resource));
        return resource;
    }

    private Resource binned() {
        Resource file = stored(file());
        file.moveToRecycleBin(Instant.now());
        return file;
    }

    private void active(Resource file) {
        FileVersion version = FileVersion.createPending(
                file, 1, "objects/blob", Instant.now(), 10, 20, new byte[32], 1, owner);
        when(versions.findByResource_IdAndStatus(file.getId(), FileVersionStatus.ACTIVE))
                .thenReturn(Optional.of(version));
    }

    private static <T> T withId(T entity) {
        ReflectionTestUtils.setField(entity, "id", UUID.randomUUID());
        return entity;
    }

    private static void assertError(ThrowingCallable call, ErrorCode expected) {
        assertThatThrownBy(call).isInstanceOfSatisfying(ApiException.class,
                exception -> assertThat(exception.getErrorCode()).isEqualTo(expected));
    }
}
