package com.omcryfio.resource.services;

import com.omcryfio.account.domain.Account;
import com.omcryfio.common.exception.ApiException;
import com.omcryfio.common.exception.ErrorCode;
import com.omcryfio.resource.domain.FileVersion;
import com.omcryfio.resource.domain.FileVersionKeyEnvelope;
import com.omcryfio.resource.domain.Resource;
import com.omcryfio.resource.domain.enums.FileVersionStatus;
import com.omcryfio.resource.domain.enums.ResourceType;
import com.omcryfio.resource.dto.BrowseResourceResponse;
import com.omcryfio.resource.dto.PrepareDownloadResponse;
import com.omcryfio.resource.repository.FileVersionKeyEnvelopeRepository;
import com.omcryfio.resource.repository.FileVersionRepository;
import com.omcryfio.resource.repository.ResourceRepository;
import com.omcryfio.storage.AzureBlobStorageService;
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
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class BrowseAndDownloadTest {

    private final ResourceRepository resources = mock(ResourceRepository.class);
    private final FileVersionRepository versions = mock(FileVersionRepository.class);
    private final FileVersionKeyEnvelopeRepository envelopes = mock(FileVersionKeyEnvelopeRepository.class);
    private final AzureBlobStorageService storage = mock(AzureBlobStorageService.class);
    private final BrowseResourceService browse = new BrowseResourceService(resources, versions);
    private final DownloadService downloads = new DownloadService(resources, versions, envelopes, storage);

    private final Account owner = withId(Account.createPending("owner@example.com"));
    private final UUID accountId = owner.getId();

    // --- browse

    @ParameterizedTest
    @CsvSource({"-1, 10", "0, 0", "0, 101", "2147483647, 100"})
    void refusesAnInvalidPage(int page, int size) {
        assertError(() -> browse.browse(accountId, null, page, size), ErrorCode.INVALID_REQUEST);
        verifyNoInteractions(resources);
    }

    @Test
    void listsTheRootWithSizesForFilesOnly() {
        Resource folder = withId(Resource.createFolder(owner, null, "Docs"));
        Resource file = file();
        when(resources.findVisibleRootResources(accountId, ResourceType.FOLDER, FileVersionStatus.ACTIVE,
                PageRequest.of(0, 50))).thenReturn(new SliceImpl<>(List.of(folder, file)));
        when(versions.findByResource_IdInAndStatus(List.of(file.getId()), FileVersionStatus.ACTIVE))
                .thenReturn(List.of(version(file)));

        List<BrowseResourceResponse> items = browse.browse(accountId, null, 0, 50).getContent();

        assertThat(items).extracting(BrowseResourceResponse::name).containsExactly("Docs", "report.pdf");
        assertThat(items.get(0).plaintextSizeBytes()).isNull();
        assertThat(items.get(1).plaintextSizeBytes()).isEqualTo(10);
        assertThat(items.get(1).encryptedSizeBytes()).isEqualTo(20);
    }

    @Test
    void listsTheChildrenOfAnOwnedFolder() {
        Resource folder = stored(withId(Resource.createFolder(owner, null, "Docs")));
        when(resources.findVisibleChildren(accountId, folder.getId(), ResourceType.FOLDER, FileVersionStatus.ACTIVE,
                PageRequest.of(1, 10))).thenReturn(new SliceImpl<>(List.of()));

        assertThat(browse.browse(accountId, folder.getId(), 1, 10).getContent()).isEmpty();
        verifyNoInteractions(versions);
    }

    @Test
    void onlyAnOwnedFolderCanBeOpened() {
        Resource file = stored(file());

        assertError(() -> browse.browse(accountId, UUID.randomUUID(), 0, 10), ErrorCode.RESOURCE_NOT_FOUND);
        assertError(() -> browse.browse(accountId, file.getId(), 0, 10), ErrorCode.INVALID_REQUEST);
    }

    // --- download

    @Test
    void preparesADownloadWithTheCallersKey() {
        Resource file = lockable(file());
        FileVersion version = active(file);
        when(envelopes.findByFileVersion_IdAndRecipientAccount_Id(version.getId(), accountId))
                .thenReturn(Optional.of(FileVersionKeyEnvelope.create(version, owner, new byte[]{(byte) 0xFB, (byte) 0xFF})));
        Instant expiresAt = Instant.now().plusSeconds(900);
        when(storage.preparedDownload("objects/blob"))
                .thenReturn(new AzureBlobStorageService.PreparedDownload("https://blob.example/get", expiresAt));

        PrepareDownloadResponse response = downloads.prepareDownload(accountId, file.getId());

        assertThat(response.encryptedDek()).isEqualTo("-_8");
        assertThat(response.downloadUrl()).isEqualTo("https://blob.example/get");
        assertThat(response.downloadUrlExpiresAt()).isEqualTo(expiresAt);
        assertThat(response.chunkCount()).isEqualTo(1);
    }

    @Test
    void refusesMissingBinnedOrUnfinishedFilesAndFolders() {
        assertError(() -> downloads.prepareDownload(accountId, UUID.randomUUID()), ErrorCode.RESOURCE_NOT_FOUND);

        Resource binned = lockable(file());
        binned.moveToRecycleBin(Instant.now());
        assertError(() -> downloads.prepareDownload(accountId, binned.getId()), ErrorCode.RESOURCE_NOT_FOUND);

        Resource folder = lockable(withId(Resource.createFolder(owner, null, "Docs")));
        assertError(() -> downloads.prepareDownload(accountId, folder.getId()), ErrorCode.INVALID_REQUEST);

        Resource unfinished = lockable(file());
        assertError(() -> downloads.prepareDownload(accountId, unfinished.getId()), ErrorCode.RESOURCE_NOT_FOUND);

        verifyNoInteractions(storage);
    }

    @Test
    void noLinkIsIssuedWithoutAKeyForTheCaller() {
        Resource file = lockable(file());
        active(file);

        assertError(() -> downloads.prepareDownload(accountId, file.getId()), ErrorCode.FORBIDDEN);
        verifyNoInteractions(storage);
    }

    private Resource file() {
        return withId(Resource.createFile(owner, owner, null, "report.pdf", "pdf"));
    }

    private FileVersion version(Resource file) {
        return withId(FileVersion.createPending(
                file, 1, "objects/blob", Instant.now(), 10, 20, new byte[32], 1, owner));
    }

    private FileVersion active(Resource file) {
        FileVersion version = version(file);
        when(versions.findByResource_IdAndStatus(file.getId(), FileVersionStatus.ACTIVE))
                .thenReturn(Optional.of(version));
        return version;
    }

    private Resource stored(Resource resource) {
        when(resources.findByIdAndOwner_Id(resource.getId(), accountId)).thenReturn(Optional.of(resource));
        return resource;
    }

    private Resource lockable(Resource resource) {
        when(resources.findOwnedForUpdate(resource.getId(), accountId)).thenReturn(Optional.of(resource));
        return resource;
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
