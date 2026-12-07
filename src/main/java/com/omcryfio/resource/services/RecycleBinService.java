package com.omcryfio.resource.services;

import com.omcryfio.common.exception.ApiException;
import com.omcryfio.common.exception.ErrorCode;
import com.omcryfio.resource.domain.Resource;
import com.omcryfio.resource.domain.enums.FileVersionStatus;
import com.omcryfio.resource.domain.enums.ResourceType;
import com.omcryfio.resource.dto.RecycleBinFileResponse;
import com.omcryfio.resource.repository.FileVersionRepository;
import com.omcryfio.resource.repository.ResourceRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Slice;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class RecycleBinService {
    private final ResourceRepository resourceRepository;
    private final FileVersionRepository fileVersionRepository;

    @Transactional
    public void moveFileToBin(UUID accountId,UUID resourceId){
        Resource resource = resourceRepository.findOwnedForUpdate(resourceId,accountId)
                .orElseThrow(() -> new ApiException(ErrorCode.RESOURCE_NOT_FOUND,"File was not found"));

        if(resource.getResourceType() != ResourceType.FILE){
            throw new ApiException(ErrorCode.INVALID_REQUEST,"Only files can be moved to the Recycle Bin");
        }
        if(resource.isInRecycleBin()){
            throw new ApiException(ErrorCode.CONFLICT,"File is already in the Recycle Bin");
        }
        if(fileVersionRepository.findByResource_IdAndStatus(resourceId, FileVersionStatus.ACTIVE).isEmpty()){
            throw new ApiException(ErrorCode.RESOURCE_NOT_FOUND,"File was not found");
        }
        resource.moveToRecycleBin(Instant.now());
    }
    @Transactional(readOnly = true)
    public Slice<RecycleBinFileResponse> listFiles(UUID accountId,int page,int size){
        if(page < 0){
            throw new ApiException(ErrorCode.INVALID_REQUEST,"Page cannot be negative");
        }
        if (size < 1 || size > 100) {
            throw new ApiException(ErrorCode.INVALID_REQUEST, "Size must be between 1 and 100");
        }
        if ((long) page * size > Integer.MAX_VALUE) {
            throw new ApiException(ErrorCode.INVALID_REQUEST, "Request page is too large");
        }
        return resourceRepository.findRecycleBinFiles(accountId, PageRequest.of(page,size))
                .map(resource -> new RecycleBinFileResponse(
                        resource.getId(),
                        resource.getName(),
                        resource.getFileExtension(),
                        resource.getParentFolder() == null ? null : resource.getParentFolder().getId(),
                        resource.getDeletedAt()
                ));
    }

    @Transactional
    public void restoreFile(UUID accountId,UUID resourceId){
        Resource resource = resourceRepository
                .findOwnedForUpdate(resourceId,accountId)
                .orElseThrow(()->new ApiException(ErrorCode.RESOURCE_NOT_FOUND,"File was not found in the Recycle Bin"));

        if(!resource.isInRecycleBin()){
            throw new ApiException(ErrorCode.RESOURCE_NOT_FOUND, "File was not found in the Recycle Bin");
        }
        resource.restoreFromRecycleBin();
    }
}
