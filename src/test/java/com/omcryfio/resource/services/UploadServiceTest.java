package com.omcryfio.resource.services;

import com.azure.storage.blob.models.BlobStorageException;
import com.omcryfio.account.domain.Account;
import com.omcryfio.account.repository.AccountRepository;
import com.omcryfio.common.exception.ErrorCode;
import com.omcryfio.resource.domain.FileVersion;
import com.omcryfio.resource.domain.FileVersionKeyEnvelope;
import com.omcryfio.resource.domain.Resource;
import com.omcryfio.resource.domain.enums.FileVersionStatus;
import com.omcryfio.resource.dto.CompleteUploadResponse;
import com.omcryfio.resource.dto.InitializeUploadRequest;
import com.omcryfio.resource.dto.InitializeUploadResponse;
import com.omcryfio.resource.dto.UploadHeartbeatResponse;
import com.omcryfio.resource.repository.FileVersionKeyEnvelopeRepository;
import com.omcryfio.resource.repository.FileVersionRepository;
import com.omcryfio.resource.repository.ResourceRepository;
import com.omcryfio.storage.AzureBlobStorageService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;

import java.time.Instant;
import java.util.Base64;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static com.omcryfio.resource.services.UploadFixtures.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class UploadServiceTest {

    private static final long BLOCK = 16L * 1024 * 1024;

    private final AccountRepository accounts = mock(AccountRepository.class);
    private final ResourceRepository resources = mock(ResourceRepository.class);
    private final FileVersionRepository versions = mock(FileVersionRepository.class);
    private final FileVersionKeyEnvelopeRepository envelopes = mock(FileVersionKeyEnvelopeRepository.class);
    private final AzureBlobStorageService storage = mock(AzureBlobStorageService.class);
    private final PlatformTransactionManager transactions = mock(PlatformTransactionManager.class);
    private final FileVerificationService verification = mock(FileVerificationService.class);
    private final UploadService service = new UploadService(
            accounts, resources, versions, envelopes, storage, transactions, verification);

    private final Account owner = account();
    private final Instant linkExpiry = Instant.now().plusSeconds(900);

    @BeforeEach
    void setUp() {
        when(transactions.getTransaction(any())).thenReturn(new SimpleTransactionStatus());
        when(accounts.findByIdForUpdate(owner.getId())).thenReturn(Optional.of(owner));
        link(linkExpiry);
    }

    // --- initialize

    @Test
    void initializeCreatesAPendingFileWithTheOwnersKey() {
        InitializeUploadResponse response = service.initializeUpload(owner.getId(), request(null, 100));

        assertThat(response.uploadUrl()).isEqualTo("https://blob.example/upload");
        assertThat(response.uploadUrlExpiresAt()).isEqualTo(linkExpiry);
        assertThat(response.blockSizeBytes()).isEqualTo(BLOCK);
        ArgumentCaptor<FileVersion> version = ArgumentCaptor.forClass(FileVersion.class);
        verify(versions).save(version.capture());
        assertThat(version.getValue().getStatus()).isEqualTo(FileVersionStatus.PENDING_UPLOAD);
        assertThat(version.getValue().getStorageObjectKey()).startsWith("objects/");
        assertThat(version.getValue().getResource().getFileExtension()).isEqualTo("pdf");
        verify(envelopes).save(any(FileVersionKeyEnvelope.class));
    }

    @ParameterizedTest
    @CsvSource({"1, 1", "16777216, 1", "16777217, 2"})
    void countsSixteenMebibyteBlocks(long size, int blocks) {
        assertThat(service.initializeUpload(owner.getId(), request(null, size)).blockCount()).isEqualTo(blocks);
    }

    @ParameterizedTest
    @ValueSource(longs = {0, 50_000L * 16 * 1024 * 1024 + 1})
    void refusesAnImpossibleSizeBeforeAskingStorageForALink(long size) {
        assertError(() -> service.initializeUpload(owner.getId(), request(null, size)), ErrorCode.INVALID_REQUEST);
        verifyNoInteractions(storage);
    }

    @Test
    void allowsAFileThatExactlyFillsTheQuota() {
        usedBytes(Account.DEFAULT_QUOTA_BYTES - 100);

        assertThat(service.initializeUpload(owner.getId(), request(null, 100))).isNotNull();
    }

    @ParameterizedTest
    @ValueSource(longs = {1, 200})
    void refusesAFileOverTheQuota(long overBy) {
        usedBytes(Account.DEFAULT_QUOTA_BYTES - 100 + overBy);

        assertError(() -> service.initializeUpload(owner.getId(), request(null, 100)), ErrorCode.QUOTA_EXCEEDED);
        assertNothingSaved();
    }

    @Test
    void theDestinationMustBeAFolderOwnedByTheCaller() {
        UUID missing = UUID.randomUUID();
        assertError(() -> service.initializeUpload(owner.getId(), request(missing, 100)),
                ErrorCode.RESOURCE_NOT_FOUND);

        Resource file = withId(Resource.createFile(owner, owner, null, "a.txt", "txt"));
        when(resources.findByIdAndOwner_Id(file.getId(), owner.getId())).thenReturn(Optional.of(file));
        assertError(() -> service.initializeUpload(owner.getId(), request(file.getId(), 100)),
                ErrorCode.INVALID_REQUEST);
        assertNothingSaved();
    }

    @Test
    void acceptsExactlyOneKeyAndOnlyForTheOwner() {
        InitializeUploadRequest.KeyEnvelopeRequest own = envelope(owner.getId());

        assertError(() -> service.initializeUpload(owner.getId(), request(null, 100, List.of(own, own))),
                ErrorCode.INVALID_REQUEST);
        assertError(() -> service.initializeUpload(owner.getId(),
                request(null, 100, List.of(envelope(UUID.randomUUID())))), ErrorCode.UNAUTHORIZED);
        assertNothingSaved();
    }

    @Test
    void refusesALinkThatHasAlreadyExpired() {
        link(Instant.now().minusSeconds(1));

        assertError(() -> service.initializeUpload(owner.getId(), request(null, 100)), ErrorCode.CONFLICT);
        assertNothingSaved();
    }

    // --- complete

    @ParameterizedTest
    @ValueSource(strings = {"ACTIVE", "VERIFYING"})
    void completingAgainReturnsTheCurrentStateWithoutTouchingStorage(FileVersionStatus status) {
        FileVerificationService.UploadSnapshot snapshot = snapshot(status);

        CompleteUploadResponse response = service.completeUpload(owner.getId(), snapshot.versionId());

        assertThat(response.status()).isEqualTo(status);
        verifyNoInteractions(storage);
    }

    @ParameterizedTest
    @ValueSource(strings = {"CLEANUP_PENDING", "CLEANED"})
    void anAbandonedUploadCannotBeCompleted(FileVersionStatus status) {
        UUID versionId = snapshot(status).versionId();

        assertError(() -> service.completeUpload(owner.getId(), versionId), ErrorCode.CONFLICT);
    }

    @Test
    void aMissingBlobOrWrongSizeDoesNotStartVerification() {
        UUID versionId = snapshot(FileVersionStatus.PENDING_UPLOAD).versionId();
        BlobStorageException missing = storageError(404);
        when(storage.getMetadata("objects/blob")).thenThrow(missing);
        assertError(() -> service.completeUpload(owner.getId(), versionId), ErrorCode.CONFLICT);

        org.mockito.Mockito.reset(storage);
        when(storage.getMetadata("objects/blob"))
                .thenReturn(new AzureBlobStorageService.BlobMetadata(99, "etag"));
        assertError(() -> service.completeUpload(owner.getId(), versionId), ErrorCode.CONFLICT);

        verify(verification, never()).startVerification(any(), any(), anyString(), org.mockito.ArgumentMatchers.anyLong(), anyString());
    }

    @Test
    void otherStorageErrorsAreNotHidden() {
        UUID versionId = snapshot(FileVersionStatus.PENDING_UPLOAD).versionId();
        BlobStorageException outage = storageError(500);
        when(storage.getMetadata("objects/blob")).thenThrow(outage);

        assertThatThrownBy(() -> service.completeUpload(owner.getId(), versionId)).isSameAs(outage);
    }

    @Test
    void aMatchingBlobStartsVerificationWithItsEtag() {
        UUID versionId = snapshot(FileVersionStatus.PENDING_UPLOAD).versionId();
        when(storage.getMetadata("objects/blob"))
                .thenReturn(new AzureBlobStorageService.BlobMetadata(100, "etag"));

        service.completeUpload(owner.getId(), versionId);

        verify(verification).startVerification(owner.getId(), versionId, "objects/blob", 100, "etag");
    }

    // --- heartbeat and link renewal

    @Test
    void aHeartbeatRecordsActivityOnAPendingUpload() {
        FileVersion version = pendingVersion(100);
        when(versions.findForUpdate(version.getId(), owner.getId())).thenReturn(Optional.of(version));

        UploadHeartbeatResponse response = service.recordHeartBeat(owner.getId(), version.getId());

        assertThat(response.lastClientActivityAt()).isNotNull();
        version.startVerification("etag");
        assertError(() -> service.recordHeartBeat(owner.getId(), version.getId()), ErrorCode.CONFLICT);
        assertError(() -> service.recordHeartBeat(owner.getId(), UUID.randomUUID()), ErrorCode.RESOURCE_NOT_FOUND);
    }

    @Test
    void renewingExtendsTheLinkOfTheSameBlob() {
        FileVersion version = renewable(pendingVersion(BLOCK + 1));

        InitializeUploadResponse response = service.renewUploadUrls(owner.getId(), version.getId());

        assertThat(response.blockCount()).isEqualTo(2);
        assertThat(version.getUploadUrlExpiresAt()).isEqualTo(linkExpiry);
        verify(storage).preparedUpload("objects/blob");
    }

    @Test
    void renewalIsRefusedWhenTheUploadChangedMeanwhile() {
        FileVersion version = renewable(pendingVersion(100));
        when(versions.findForUpdate(version.getId(), owner.getId()))
                .thenReturn(Optional.of(verifyingVersion(100)));

        assertError(() -> service.renewUploadUrls(owner.getId(), version.getId()), ErrorCode.CONFLICT);
    }

    @Test
    void renewalNeedsAPendingUploadAndAUsableLink() {
        assertError(() -> service.renewUploadUrls(owner.getId(), UUID.randomUUID()), ErrorCode.RESOURCE_NOT_FOUND);

        FileVersion verifying = renewable(verifyingVersion(100));
        assertError(() -> service.renewUploadUrls(owner.getId(), verifying.getId()), ErrorCode.CONFLICT);
        verifyNoInteractions(storage);

        FileVersion pending = renewable(pendingVersion(100));
        link(Instant.now().minusSeconds(1));
        assertError(() -> service.renewUploadUrls(owner.getId(), pending.getId()), ErrorCode.CONFLICT);
    }

    @Test
    void aSuspendedAccountGetsNoNewOrRenewedLink() {
        FileVersion version = renewable(pendingVersion(100));
        Instant previousExpiry = version.getUploadUrlExpiresAt();
        owner.requestSuspension();

        assertError(() -> service.initializeUpload(owner.getId(), request(null, 100)), ErrorCode.UNAUTHORIZED);
        assertError(() -> service.renewUploadUrls(owner.getId(), version.getId()), ErrorCode.UNAUTHORIZED);

        assertNothingSaved();
        assertThat(version.getUploadUrlExpiresAt()).isEqualTo(previousExpiry);
    }

    // --- helpers

    private void link(Instant expiresAt) {
        when(storage.preparedUpload(anyString()))
                .thenReturn(new AzureBlobStorageService.PreparedUpload("https://blob.example/upload", expiresAt));
    }

    private void usedBytes(long bytes) {
        when(versions.sumEncryptedBytesByOwnerAndStatusIn(owner.getId(), FileVersionStatus.COUNTED_IN_QUOTA))
                .thenReturn(bytes);
    }

    private FileVersion renewable(FileVersion version) {
        when(versions.findByIdAndResource_Owner_Id(version.getId(), owner.getId())).thenReturn(Optional.of(version));
        when(versions.findForUpdate(version.getId(), owner.getId())).thenReturn(Optional.of(version));
        return version;
    }

    private FileVerificationService.UploadSnapshot snapshot(FileVersionStatus status) {
        FileVerificationService.UploadSnapshot snapshot = new FileVerificationService.UploadSnapshot(
                UUID.randomUUID(), UUID.randomUUID(), "objects/blob", 100, status);
        when(verification.getUploadSnapshot(owner.getId(), snapshot.versionId())).thenReturn(snapshot);
        return snapshot;
    }

    private InitializeUploadRequest request(UUID parentFolderId, long size) {
        return request(parentFolderId, size, Collections.singletonList(envelope(owner.getId())));
    }

    private static InitializeUploadRequest request(UUID parentFolderId, long size,
                                                   List<InitializeUploadRequest.KeyEnvelopeRequest> keys) {
        return new InitializeUploadRequest(parentFolderId, "report.pdf", 0, size,
                Base64.getEncoder().encodeToString(SHA256), 1, keys);
    }

    private static InitializeUploadRequest.KeyEnvelopeRequest envelope(UUID recipient) {
        return new InitializeUploadRequest.KeyEnvelopeRequest(recipient, "AQID");
    }

    private void assertNothingSaved() {
        verify(resources, never()).save(any());
        verify(versions, never()).save(any());
        verify(envelopes, never()).save(any());
    }

    private static BlobStorageException storageError(int status) {
        BlobStorageException exception = mock(BlobStorageException.class);
        when(exception.getStatusCode()).thenReturn(status);
        return exception;
    }
}
