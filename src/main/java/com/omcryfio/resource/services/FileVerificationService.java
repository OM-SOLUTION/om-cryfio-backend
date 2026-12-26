package com.omcryfio.resource.services;


import com.omcryfio.account.domain.Account;
import com.omcryfio.account.domain.enums.AccountStatus;
import com.omcryfio.account.repository.AccountRepository;
import com.omcryfio.common.exception.ApiException;
import com.omcryfio.common.exception.ErrorCode;
import com.omcryfio.resource.domain.FileVerificationJob;
import com.omcryfio.resource.domain.FileVersion;
import com.omcryfio.resource.domain.enums.FileVersionStatus;
import com.omcryfio.resource.domain.enums.VerificationJobStatus;
import com.omcryfio.resource.dto.CompleteUploadResponse;
import com.omcryfio.resource.repository.FileVerificationJobRepository;
import com.omcryfio.resource.repository.FileVersionRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.File;
import java.time.Instant;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class FileVerificationService {
    private final FileVersionRepository fileVersionRepository;
    private final FileVerificationJobRepository verificationJobRepository;
    private final AccountRepository accountRepository;

    @Transactional(readOnly = true)
    public UploadSnapshot getUploadSnapshot(UUID accountId,UUID versionId){
        FileVersion fileVersion = fileVersionRepository.findByIdAndResource_Owner_Id(versionId,accountId)
                .orElseThrow(() -> new ApiException(ErrorCode.RESOURCE_NOT_FOUND,"Upload was not found"));

        if(fileVersion.getStatus() == FileVersionStatus.VERIFYING){
            ensureVerificationHasNotFailed(versionId);
        }

        return new UploadSnapshot(
                fileVersion.getResource().getId(),
                fileVersion.getId(),
                fileVersion.getStorageObjectKey(),
                fileVersion.getEncryptedSizeBytes(),
                fileVersion.getStatus()
        );
    }

    @Transactional
    public CompleteUploadResponse startVerification(
            UUID accountId,
            UUID versionId,
            String checkedBlobName,
            long checkedSizeBytes,
            String azureETag
    ){
        Account account = accountRepository.findByIdForUpdate(accountId)
                .orElseThrow(() -> new ApiException(ErrorCode.UNAUTHORIZED));

        if(account.getStatus() != AccountStatus.ACTIVE){
            throw new ApiException(ErrorCode.UNAUTHORIZED, "Account is not active");
        }
        FileVersion fileVersion = fileVersionRepository.findForUpdate(versionId,accountId)
                .orElseThrow(() -> new ApiException(ErrorCode.RESOURCE_NOT_FOUND, "Upload was not found"));

        if(
            !fileVersion.getStorageObjectKey().equals(checkedBlobName) ||
            fileVersion.getEncryptedSizeBytes() != checkedSizeBytes
        ){
            throw new ApiException(ErrorCode.CONFLICT, "Upload information changed before verification started");
        }
        if(fileVersion.getStatus() == FileVersionStatus.ACTIVE){
            return completionResponse(fileVersion);
        }
        if (fileVersion.getStatus() == FileVersionStatus.VERIFYING){
            ensureVerificationHasNotFailed(versionId);
            if(!fileVersion.getVerificationEtag().equals(azureETag)){
                throw new ApiException(ErrorCode.CONFLICT,"Upload is already being verified with a different blob state");
            }
            return completionResponse(fileVersion);
        }
        if(fileVersion.getStatus() != FileVersionStatus.PENDING_UPLOAD){
            throw new ApiException(ErrorCode.CONFLICT,"Upload is not pending");
        }
        fileVersion.startVerification(azureETag);
        FileVerificationJob job = FileVerificationJob.create(
                fileVersion,
                Instant.now()
        );
        verificationJobRepository.save(job);
        return completionResponse(fileVersion);
    }



    private void ensureVerificationHasNotFailed(UUID versionId){
        FileVerificationJob job = verificationJobRepository.findByFileVersion_Id(versionId)
                .orElseThrow(() -> new IllegalStateException("Verifying upload has no verification job"));

        if(job.getStatus() == VerificationJobStatus.FAILED){
            throw new ApiException(ErrorCode.CONFLICT,"Upload verification failed");
        }
    }
    private CompleteUploadResponse completionResponse(FileVersion fileVersion){
        return new CompleteUploadResponse(
                fileVersion.getResource().getId(),
                fileVersion.getId(),
                fileVersion.getStatus()
        );
    }
    public record UploadSnapshot(
            UUID resourceId,
            UUID versionId,
            String blobName,
            long expectedSizeBytes,
            FileVersionStatus status
    ){}
}
