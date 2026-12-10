package com.omcryfio.resource.services;

import com.omcryfio.common.exception.ApiException;
import com.omcryfio.common.exception.ErrorCode;
import com.omcryfio.resource.domain.FileVerificationJob;
import com.omcryfio.resource.domain.FileVersion;
import com.omcryfio.resource.domain.enums.VerificationJobStatus;
import com.omcryfio.resource.dto.UploadStatusResponse;
import com.omcryfio.resource.repository.FileVerificationJobRepository;
import com.omcryfio.resource.repository.FileVersionRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.omcryfio.resource.dto.UploadStatusResponse.UploadStatus;

import java.util.UUID;

@Service
@RequiredArgsConstructor
public class UploadStatusService {
    private final FileVersionRepository fileVersionRepository;
    private final FileVerificationJobRepository verificationJobRepository;

    @Transactional(readOnly = true)
    public UploadStatusResponse getStatus(UUID accountId,UUID versionId){
        FileVersion fileVersion = fileVersionRepository.findByIdAndResource_Owner_Id(versionId,accountId)
                .orElseThrow(()->new ApiException(ErrorCode.RESOURCE_NOT_FOUND, "Upload was not found"));

        UploadStatus status = switch (fileVersion.getStatus()){
            case PENDING_UPLOAD -> UploadStatus.PENDING_UPLOAD;
            case VERIFYING -> resolveVerificationStatus(versionId);
            case ACTIVE -> UploadStatus.ACTIVE;
            case CLEANUP_PENDING -> UploadStatus.CLEANUP_PENDING;
            case CLEANED -> UploadStatus.CLEANED;
        };
        return new UploadStatusResponse(
                fileVersion.getResource().getId(),
                fileVersion.getId(),
                status
        );
    }
    private UploadStatus resolveVerificationStatus(UUID versionId){
        FileVerificationJob job = verificationJobRepository.findByFileVersion_Id(versionId)
                .orElseThrow(() -> new IllegalStateException("Verifying upload has no verification job"));
        if(job.getStatus() == VerificationJobStatus.FAILED){
            return UploadStatus.FAILED;
        }
        return UploadStatus.VERIFYING;

    }
}
