package com.omcryfio.resource.services;

import com.omcryfio.account.domain.Account;
import com.omcryfio.account.registration.application.Base64ValueDecoder;
import com.omcryfio.account.repository.AccountRepository;
import com.omcryfio.common.exception.ApiException;
import com.omcryfio.common.exception.ErrorCode;
import com.omcryfio.resource.domain.*;
import com.omcryfio.resource.domain.enums.FileVersionStatus;
import com.omcryfio.resource.domain.enums.ResourceType;
import com.omcryfio.resource.dto.*;
import com.omcryfio.resource.repository.FileVersionKeyEnvelopeRepository;
import com.omcryfio.resource.repository.FileVersionRepository;
import com.omcryfio.resource.repository.ResourceRepository;
import com.omcryfio.storage.GarageUploadUrlService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import software.amazon.awssdk.services.s3.model.S3Exception;
import software.amazon.awssdk.services.s3.model.NoSuchUploadException;

import java.time.Instant;
import java.util.*;

@Slf4j
@Service
@RequiredArgsConstructor
public class UploadService {
    private final AccountRepository accountRepository;
    private final ResourceRepository resourceRepository;
    private final FileVersionRepository fileVersionRepository;
    private final FileVersionKeyEnvelopeRepository fileVersionKeyEnvelopeRepository;

    private final GarageUploadUrlService garageUploadUrlService;

    @Transactional
    public InitializeUploadResponse initializeUpload(UUID accountId, InitializeUploadRequest request) {
        byte[] ciphertextSha256 = Base64ValueDecoder.decodeExactly(
                request.ciphertextSha256(),
                "ciphertextSha256",
                32
        );
        Account uploader = accountRepository.findByIdForUpdate(accountId)
                .orElseThrow(() -> new ApiException(ErrorCode.UNAUTHORIZED));
        Resource parentFolder = findDestinationFolder(request.parentFolderId(), accountId);
        Account owner = parentFolder == null ? uploader : parentFolder.getOwner();
        checkQuota(owner, request.encryptedSizeBytes());
        // NOTE: Sharing is not implemented yet, so only the Owner may receive an envelope in this first upload flow.
        byte[] ownerEnvelope = decodeOwnerEnvelope(request, owner);
        Resource file = Resource.createFile(
                owner,
                uploader,
                parentFolder,
                request.fileName(),
                Resource.extractFileExtension(request.fileName())
        );
        resourceRepository.save(file);
        String storageObjectKey = "objects/" + UUID.randomUUID();
        GarageUploadUrlService.PreparedUpload preparedUpload = garageUploadUrlService.prepareUpload(
                storageObjectKey,
                request.encryptedSizeBytes()
        );
        if (preparedUpload.multipart()) {
            abortMultipartUploadAfterRollback(storageObjectKey, preparedUpload.multipartUploadId());
        }
        FileVersion fileVersion = FileVersion.createPending(
                file,
                1,
                storageObjectKey,
                preparedUpload.lastUrlExpiresAt(),
                request.plaintextSizeBytes(),
                request.encryptedSizeBytes(),
                ciphertextSha256,
                request.chunkCount(),
                uploader
        );
        if (preparedUpload.multipart()) {
            fileVersion.setMultipartUploadId(preparedUpload.multipartUploadId());
        }
        fileVersionRepository.save(fileVersion);
        fileVersionKeyEnvelopeRepository.save(FileVersionKeyEnvelope.create(fileVersion, owner, ownerEnvelope));
        List<InitializeUploadResponse.UploadPartResponse> uploadParts = preparedUpload.uploadParts()
                .stream().map(part -> new InitializeUploadResponse.UploadPartResponse(
                        part.partNumber(),
                        part.expectedSizeBytes(),
                        part.uploadUrl()
                )).toList();
        return new InitializeUploadResponse(
                file.getId(),
                fileVersion.getId(),
                preparedUpload.multipart(),
                GarageUploadUrlService.MULTIPART_PART_SIZE_BYTES,
                preparedUpload.firstUrlExpiresAt(),
                uploadParts
        );
    }

    @Transactional
    public CompleteUploadResponse completeUpload(UUID accountId, UUID versionId, CompleteUploadRequest request) {
        FileVersion fileVersion = fileVersionRepository.findForUpdate(versionId, accountId)
                .orElseThrow(() -> new ApiException(ErrorCode.RESOURCE_NOT_FOUND, "Upload was not found"));

        if (fileVersion.getStatus() != FileVersionStatus.PENDING_UPLOAD) {
            throw new ApiException(ErrorCode.CONFLICT, "Upload is not pending");
        }
        String temporaryObjectKey = fileVersion.getStorageObjectKey();

        if (fileVersion.getMultipartUploadId() == null) {
            if (!request.parts().isEmpty()) {
                throw new ApiException(ErrorCode.INVALID_REQUEST, "A single-part upload must not contain multipart parts");
            }
        } else {
            completeMultipartUpload(fileVersion, request);
        }
        String finalObjectKey = "objects/verified/" + fileVersion.getId();

        try {
            garageUploadUrlService.copyObject(temporaryObjectKey, finalObjectKey);

            try {
                boolean ciphertextMatches = garageUploadUrlService.matchesExpectedObject(
                        finalObjectKey,
                        fileVersion.getEncryptedSizeBytes(),
                        fileVersion.getCiphertextSha256()
                );

                if (!ciphertextMatches) {
                    throw new ApiException(
                            ErrorCode.CONFLICT,
                            "Uploaded ciphertext size or SHA-256 does not match"
                    );
                }
            } catch (RuntimeException verificationException) {
                try {
                    garageUploadUrlService.deleteObject(finalObjectKey);
                } catch (RuntimeException cleanupException) {
                    log.warn("Could not delete failed verification object: {}", finalObjectKey, cleanupException);
                }

                throw verificationException;
            }
        } catch (S3Exception exception) {
            if (exception.statusCode() == 404) {
                throw new ApiException(ErrorCode.CONFLICT, "Uploaded ciphertext was not found in storage");
            }

            throw exception;
        }

        Instant activatedAt = Instant.now();
        fileVersion.activateFinalCopy(finalObjectKey, activatedAt);
        deleteTemporaryObjectAfterCommit(temporaryObjectKey);
        return new CompleteUploadResponse(
                fileVersion.getResource().getId(),
                fileVersion.getId(),
                activatedAt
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
    @Transactional
    public InitializeUploadResponse renewUploadUrls(UUID accountId, UUID versionId) {
        FileVersion fileVersion = fileVersionRepository.findForUpdate(versionId, accountId)
                .orElseThrow(() -> new ApiException(
                        ErrorCode.RESOURCE_NOT_FOUND,
                        "Upload was not found"
                ));

        if (fileVersion.getStatus() != FileVersionStatus.PENDING_UPLOAD) {
            throw new ApiException(ErrorCode.CONFLICT, "Upload is not pending");
        }

        if (fileVersion.getMultipartUploadId() != null) {
            try {
                garageUploadUrlService.findLatestCompletedPartTime(
                        fileVersion.getStorageObjectKey(),
                        fileVersion.getMultipartUploadId()
                );
            } catch (S3Exception exception) {
                String errorCode = exception.awsErrorDetails() == null
                        ? null
                        : exception.awsErrorDetails().errorCode();

                if (exception instanceof NoSuchUploadException
                        || "NoSuchUpload".equals(errorCode)) {
                    throw new ApiException(
                            ErrorCode.CONFLICT,
                            "Multipart upload is no longer available; start a new upload"
                    );
                }

                throw exception;
            }
        }

        GarageUploadUrlService.PreparedUpload preparedUpload =
                garageUploadUrlService.renewUploadUrls(
                        fileVersion.getStorageObjectKey(),
                        fileVersion.getEncryptedSizeBytes(),
                        fileVersion.getMultipartUploadId()
                );

        fileVersion.recordIssueUploadUrls(preparedUpload.lastUrlExpiresAt(), Instant.now());

        List<InitializeUploadResponse.UploadPartResponse> uploadParts =
                preparedUpload.uploadParts().stream()
                        .map(part -> new InitializeUploadResponse.UploadPartResponse(
                                part.partNumber(),
                                part.expectedSizeBytes(),
                                part.uploadUrl()
                        ))
                        .toList();

        return new InitializeUploadResponse(
                fileVersion.getResource().getId(),
                fileVersion.getId(),
                preparedUpload.multipart(),
                GarageUploadUrlService.MULTIPART_PART_SIZE_BYTES,
                preparedUpload.firstUrlExpiresAt(),
                uploadParts
        );
    }

    private void completeMultipartUpload(FileVersion fileVersion, CompleteUploadRequest request) {

        int expectedPartCount = Math.toIntExact(((fileVersion.getEncryptedSizeBytes() - 1) / GarageUploadUrlService.MULTIPART_PART_SIZE_BYTES) + 1);

        if (request.parts().size() != expectedPartCount) {
            throw new ApiException(ErrorCode.INVALID_REQUEST, "Incorrect number of multipart upload parts");
        }

        Set<Integer> partNumbers = new HashSet<>();
        for (CompleteUploadRequest.CompletedUploadRequest part : request.parts()) {
            if (part == null || part.partNumber() > expectedPartCount || !partNumbers.add(part.partNumber())) {
                throw new ApiException(ErrorCode.INVALID_REQUEST, "Multipart upload parts are invalid");
            }
        }


        List<GarageUploadUrlService.CompletedUploadPart> parts = request.parts()
                .stream()
                .sorted(Comparator.comparingInt(CompleteUploadRequest.CompletedUploadRequest::partNumber))
                .map(part -> new GarageUploadUrlService.CompletedUploadPart(part.partNumber(), part.eTag()))
                .toList();
        try {
            garageUploadUrlService.completeMultipartUpload(
                    fileVersion.getStorageObjectKey(),
                    fileVersion.getMultipartUploadId(),
                    parts
            );
        } catch (S3Exception exception) {
            String errorCode = exception.awsErrorDetails() == null ? null : exception.awsErrorDetails().errorCode();
            if (!"NoSuchUpload".equals(errorCode)) {
                throw exception;
            }
        }

    }

    private void abortMultipartUploadAfterRollback(String storageObjectKey, String uploadId) {
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCompletion(int status) {
                if (status != TransactionSynchronization.STATUS_ROLLED_BACK) {
                    return;
                }
                try {
                    garageUploadUrlService.abortMultipartUpload(storageObjectKey, uploadId);
                } catch (RuntimeException exception) {
                    log.warn("Could not abort multipart upload for object: {}", storageObjectKey, exception);
                }
            }

                }
        );
    }

    private void deleteTemporaryObjectAfterCommit(String temporaryObjectKey) {
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                try {
                    garageUploadUrlService.deleteObject(temporaryObjectKey);
                } catch (RuntimeException exception) {
                    log.warn("Could not delete temporary upload object: {}", temporaryObjectKey, exception);
                }
            }
        });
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
                List.of(FileVersionStatus.PENDING_UPLOAD, FileVersionStatus.CLEANUP_PENDING, FileVersionStatus.ACTIVE)
        );
        if (reservedOrUsedBytes > owner.getQuotaBytes() || incomingEncryptedBytes > owner.getQuotaBytes() - reservedOrUsedBytes) {
            throw new ApiException(ErrorCode.CONFLICT, "Storage quota would be exceeded");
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
