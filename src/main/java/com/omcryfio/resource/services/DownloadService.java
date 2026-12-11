package com.omcryfio.resource.services;

import com.omcryfio.common.exception.ApiException;
import com.omcryfio.common.exception.ErrorCode;
import com.omcryfio.resource.domain.*;
import com.omcryfio.resource.domain.enums.FileVersionStatus;
import com.omcryfio.resource.domain.enums.ResourceType;
import com.omcryfio.resource.dto.PrepareDownloadResponse;
import com.omcryfio.resource.repository.FileVersionKeyEnvelopeRepository;
import com.omcryfio.resource.repository.FileVersionRepository;
import com.omcryfio.resource.repository.ResourceRepository;
import com.omcryfio.storage.AzureBlobStorageService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Base64;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class DownloadService {
    private final ResourceRepository resourceRepository;
    private final FileVersionRepository fileVersionRepository;
    private final FileVersionKeyEnvelopeRepository fileVersionKeyEnvelopeRepository;
    private final AzureBlobStorageService azureBlobStorageService;

    @Transactional
    public PrepareDownloadResponse prepareDownload(UUID accountId,UUID resourceId){
        Resource file = resourceRepository.findOwnedForUpdate(resourceId,accountId)
                .orElseThrow(()->new ApiException(ErrorCode.RESOURCE_NOT_FOUND,"File was not found"));

        if (file.isInRecycleBin()) {
            throw new ApiException(ErrorCode.RESOURCE_NOT_FOUND, "File was not found");
        }

        if (file.getResourceType() != ResourceType.FILE) {
            throw new ApiException(ErrorCode.INVALID_REQUEST, "The resource is not a file");
        }

        FileVersion activeVersion = fileVersionRepository.findByResource_IdAndStatus(resourceId, FileVersionStatus.ACTIVE)
                .orElseThrow(()->new ApiException(ErrorCode.RESOURCE_NOT_FOUND,"File has no active version"));

        FileVersionKeyEnvelope envelope = fileVersionKeyEnvelopeRepository.findByFileVersion_IdAndRecipientAccount_Id(activeVersion.getId(),accountId)
                .orElseThrow(()->new ApiException(ErrorCode.FORBIDDEN,"No decryption envelope is available"));
        AzureBlobStorageService.PreparedDownload preparedDownload = azureBlobStorageService.preparedDownload(activeVersion.getStorageObjectKey());

        return new PrepareDownloadResponse(
                Base64.getUrlEncoder().withoutPadding().encodeToString(envelope.getEncryptedDek()),
                activeVersion.getPlaintextSizeBytes(),
                activeVersion.getEncryptedSizeBytes(),
                activeVersion.getChunkCount(),
                preparedDownload.downloadUrl(),
                preparedDownload.expiresAt()
        );
    }
}
