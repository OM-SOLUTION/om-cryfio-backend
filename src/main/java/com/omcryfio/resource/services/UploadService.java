package com.omcryfio.resource.services;

import com.azure.storage.blob.models.BlobStorageException;
import com.omcryfio.account.domain.Account;
import com.omcryfio.account.domain.enums.AccountStatus;
import com.omcryfio.account.repository.AccountRepository;
import com.omcryfio.account.services.Base64ValueDecoder;
import com.omcryfio.common.exception.ApiException;
import com.omcryfio.common.exception.ErrorCode;
import com.omcryfio.resource.domain.FileVersion;
import com.omcryfio.resource.domain.FileVersionKeyEnvelope;
import com.omcryfio.resource.domain.Resource;
import com.omcryfio.resource.domain.enums.FileVersionStatus;
import com.omcryfio.resource.domain.enums.ResourceType;
import com.omcryfio.resource.dto.CompleteUploadResponse;
import com.omcryfio.resource.dto.InitializeUploadRequest;
import com.omcryfio.resource.dto.InitializeUploadResponse;
import com.omcryfio.resource.dto.UploadHeartbeatResponse;
import com.omcryfio.resource.repository.FileVersionKeyEnvelopeRepository;
import com.omcryfio.resource.repository.FileVersionRepository;
import com.omcryfio.resource.repository.ResourceRepository;
import com.omcryfio.storage.AzureBlobStorageService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class UploadService {
    private static final long AZURE_BLOCK_SIZE_BYTES = 16L * 1024L * 1024L;
    private static final int AZURE_MAX_BLOCKS = 50_000;
    private static final String AZURE_STORAGE_SERVICE_VERSION = "2026-04-06";


    private final AccountRepository accountRepository;
    private final ResourceRepository resourceRepository;
    private final FileVersionRepository fileVersionRepository;
    private final FileVersionKeyEnvelopeRepository fileVersionKeyEnvelopeRepository;
    private final AzureBlobStorageService azureBlobStorageService;
    private final PlatformTransactionManager transactionManager;
    private final FileVerificationService fileVerificationService;


    @Transactional(propagation = Propagation.NEVER)
    public InitializeUploadResponse initializeUpload(UUID accountId, InitializeUploadRequest request) {
        byte[] ciphertextSha256 = Base64ValueDecoder.decodeExactly(
                request.ciphertextSha256(),
                "ciphertextSha256",
                32
        );
        int blockCount = calculateBlockCount(request.encryptedSizeBytes());
        String blobName = "objects/" + UUID.randomUUID();

        AzureBlobStorageService.PreparedUpload preparedUpload = azureBlobStorageService.preparedUpload(blobName);

        TransactionTemplate transaction = new TransactionTemplate(transactionManager);
        return Objects.requireNonNull(transaction.execute(status -> {
            Account uploader = accountRepository.findByIdForUpdate(accountId)
                    .orElseThrow(() -> new ApiException(ErrorCode.UNAUTHORIZED));
            if (uploader.getStatus() != AccountStatus.ACTIVE) {
                throw new ApiException(ErrorCode.UNAUTHORIZED, "Account is not active");
            }
            Resource parentFolder = findDestinationFolder(request.parentFolderId(), accountId);

            Account owner = parentFolder == null ? uploader : parentFolder.getOwner();

            checkQuota(owner, request.encryptedSizeBytes());

            byte[] ownerEnvelope = decodeOwnerEnvelope(request, owner);

            if (!preparedUpload.expiresAt().isAfter(Instant.now())) {
                throw new ApiException(ErrorCode.CONFLICT, "Upload link expired before initialization completed");
            }

            Resource file = Resource.createFile(
                    owner,
                    uploader,
                    parentFolder,
                    request.fileName(),
                    Resource.extractFileExtension(request.fileName())
            );
            resourceRepository.save(file);
            FileVersion fileVersion = FileVersion.createPending(
                    file,
                    1,
                    blobName,
                    preparedUpload.expiresAt(),
                    request.plaintextSizeBytes(),
                    request.encryptedSizeBytes(),
                    ciphertextSha256,
                    request.chunkCount(),
                    uploader
            );
            fileVersionRepository.save(fileVersion);
            fileVersionKeyEnvelopeRepository.save(FileVersionKeyEnvelope.create(
                    fileVersion, owner, ownerEnvelope
            ));
            return new InitializeUploadResponse(
                    file.getId(),
                    fileVersion.getId(),
                    preparedUpload.uploadUrl(),
                    preparedUpload.expiresAt(),
                    AZURE_BLOCK_SIZE_BYTES,
                    blockCount,
                    AZURE_STORAGE_SERVICE_VERSION
            );
        }));
    }


    @Transactional(propagation = Propagation.NEVER)
    public CompleteUploadResponse completeUpload(UUID accountId, UUID versionId) {
        FileVerificationService.UploadSnapshot snapshot =
                fileVerificationService.getUploadSnapshot(accountId, versionId);

        if (
                snapshot.status() == FileVersionStatus.ACTIVE ||
                        snapshot.status() == FileVersionStatus.VERIFYING
        ) {
            return new CompleteUploadResponse(
                    snapshot.resourceId(),
                    snapshot.versionId(),
                    snapshot.status()
            );
        }

        if (snapshot.status() != FileVersionStatus.PENDING_UPLOAD) {
            throw new ApiException(ErrorCode.CONFLICT, "Upload is not pending");
        }
        AzureBlobStorageService.BlobMetadata metadata;
        try {
            metadata = azureBlobStorageService.getMetadata(snapshot.blobName());
        } catch (BlobStorageException exception) {
            if (exception.getStatusCode() == 404) {
                throw new ApiException(ErrorCode.CONFLICT, "Uploaded blob was not found in Azure");
            }
            throw exception;
        }
        if (metadata.sizeBytes() != snapshot.expectedSizeBytes()) {
            throw new ApiException(ErrorCode.CONFLICT, "Uploaded blob size does not match the declared size");
        }
        return fileVerificationService.startVerification(
                accountId,
                versionId,
                snapshot.blobName(),
                metadata.sizeBytes(),
                metadata.eTag()
        );
    }

    @Transactional
    public UploadHeartbeatResponse recordHeartBeat(UUID accountId, UUID versionId) {
        FileVersion fileVersion = fileVersionRepository.findForUpdate(versionId, accountId)
                .orElseThrow(() -> new ApiException(ErrorCode.RESOURCE_NOT_FOUND, "Upload was not found"));
        if (fileVersion.getStatus() != FileVersionStatus.PENDING_UPLOAD) {
            throw new ApiException(ErrorCode.CONFLICT, "Upload is not pending");
        }
        fileVersion.recordClientActivity(Instant.now());
        return new UploadHeartbeatResponse(fileVersion.getId(), fileVersion.getLastClientActivityAt());

    }

    @Transactional(propagation = Propagation.NEVER)
    public InitializeUploadResponse renewUploadUrls(UUID accountId, UUID versionId) {
        FileVersion snapshot = fileVersionRepository.findByIdAndResource_Owner_Id(versionId, accountId)
                .orElseThrow(() -> new ApiException(ErrorCode.RESOURCE_NOT_FOUND, "Upload was not found"));
        if (snapshot.getStatus() != FileVersionStatus.PENDING_UPLOAD) {
            throw new ApiException(ErrorCode.CONFLICT, "Upload is not pending");
        }
        String blobName = snapshot.getStorageObjectKey();
        AzureBlobStorageService.PreparedUpload preparedUpload = azureBlobStorageService.preparedUpload(blobName);

        TransactionTemplate transaction = new TransactionTemplate(transactionManager);
        return Objects.requireNonNull(transaction.execute(status -> {
            Account account = accountRepository.findByIdForUpdate(accountId)
                    .orElseThrow(() -> new ApiException(ErrorCode.UNAUTHORIZED));
            if (account.getStatus() != AccountStatus.ACTIVE) {
                throw new ApiException(ErrorCode.UNAUTHORIZED, "Account is not active");
            }
            FileVersion fileVersion = fileVersionRepository.findForUpdate(versionId, accountId)
                    .orElseThrow(() -> new ApiException(ErrorCode.RESOURCE_NOT_FOUND, "Upload was not found"));
            if (
                    fileVersion.getStatus() != FileVersionStatus.PENDING_UPLOAD ||
                            !fileVersion.getStorageObjectKey().equals(blobName)
            ) {
                throw new ApiException(ErrorCode.CONFLICT, "Upload is no longer available for renewal");
            }
            Instant now = Instant.now();
            if (!preparedUpload.expiresAt().isAfter(now)) {
                throw new ApiException(ErrorCode.CONFLICT, "Upload link expired before renewal completed");
            }
            fileVersion.recordIssueUploadUrls(preparedUpload.expiresAt(), now);
            return new InitializeUploadResponse(
                    fileVersion.getResource().getId(),
                    fileVersion.getId(),
                    preparedUpload.uploadUrl(),
                    preparedUpload.expiresAt(),
                    AZURE_BLOCK_SIZE_BYTES,
                    calculateBlockCount(fileVersion.getEncryptedSizeBytes()),
                    AZURE_STORAGE_SERVICE_VERSION
            );
        }));
    }

    private int calculateBlockCount(long encryptedSizeBytes) {
        if (encryptedSizeBytes <= 0) {
            throw new ApiException(ErrorCode.INVALID_REQUEST, "Encrypted size must be greater than zero");
        }
        long blockCount = ((encryptedSizeBytes - 1) / AZURE_BLOCK_SIZE_BYTES) + 1;
        if (blockCount > AZURE_MAX_BLOCKS) {
            throw new ApiException(ErrorCode.INVALID_REQUEST, "Encrypted upload requires too many blocks");
        }
        return Math.toIntExact(blockCount);
    }

    private Resource findDestinationFolder(UUID parentFolderId, UUID accountId) {
        if (parentFolderId == null) return null;

        Resource parentFolder = resourceRepository.findByIdAndOwner_Id(parentFolderId, accountId)
                .orElseThrow(() -> new ApiException(ErrorCode.RESOURCE_NOT_FOUND, "Destination folder was not found"));
        if (parentFolder.getResourceType() != ResourceType.FOLDER) {
            throw new ApiException(ErrorCode.INVALID_REQUEST, "Destination resource must be a folder");
        }
        return parentFolder;
    }

    private void checkQuota(Account owner, long incomingEncryptedBytes) {
        long reservedOrUsedBytes = fileVersionRepository.sumEncryptedBytesByOwnerAndStatusIn(
                owner.getId(),
                FileVersionStatus.COUNTED_IN_QUOTA
        );

        if (
                reservedOrUsedBytes > owner.getQuotaBytes() ||
                        incomingEncryptedBytes > owner.getQuotaBytes() - reservedOrUsedBytes
        ) {
            throw new ApiException(ErrorCode.QUOTA_EXCEEDED);
        }
    }

    private byte[] decodeOwnerEnvelope(InitializeUploadRequest request, Account owner) {
        if (request.keyEnvelopes().size() != 1) {
            throw new ApiException(ErrorCode.INVALID_REQUEST, "Exactly one Owner envelope is required until sharing is implemented");
        }
        InitializeUploadRequest.KeyEnvelopeRequest envelope = request.keyEnvelopes().getFirst();
        if (!owner.getId().equals(envelope.recipientAccountId())) {
            throw new ApiException(ErrorCode.UNAUTHORIZED, "The envelope recipient must be the file Owner");
        }
        return Base64ValueDecoder.decodeAtLeast(envelope.encryptedDek(), "keyEnvelopes[0].encryptedDek", 1);
    }
}
