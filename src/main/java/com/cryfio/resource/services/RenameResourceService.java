package com.cryfio.resource.services;

import com.cryfio.common.exception.ApiException;
import com.cryfio.common.exception.ErrorCode;
import com.cryfio.resource.domain.enums.FileVersionStatus;
import com.cryfio.resource.domain.Resource;
import com.cryfio.resource.domain.enums.ResourceType;
import com.cryfio.resource.dto.RenameResourceRequest;
import com.cryfio.resource.dto.RenameResourceResponse;
import com.cryfio.resource.repository.FileVersionRepository;
import com.cryfio.resource.repository.ResourceRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

@Service
@RequiredArgsConstructor
public class RenameResourceService {
    private final ResourceRepository resourceRepository;
    private final FileVersionRepository fileVersionRepository;

    @Transactional
    public RenameResourceResponse rename(UUID accountId, UUID resourceId, RenameResourceRequest request){
        Resource resource = resourceRepository.findByIdAndOwner_Id(resourceId,accountId)
                .orElseThrow(() -> new ApiException(ErrorCode.RESOURCE_NOT_FOUND,"Resource was not found"));

        // A pending file should not be available for normal operations.
        if(resource.getResourceType() == ResourceType.FILE && fileVersionRepository.findByResource_IdAndStatus(resourceId, FileVersionStatus.ACTIVE).isEmpty()){
            throw new ApiException(ErrorCode.RESOURCE_NOT_FOUND, "Resource was not found");
        }
        // NOTE: For now only the owner can rename.
        resource.rename(request.name(),resource.getOwner());
        resourceRepository.saveAndFlush(resource);
        return new RenameResourceResponse(
                resource.getId(),
                resource.getResourceType(),
                resource.getName(),
                resource.getFileExtension(),
                resource.getUpdatedAt()
        );

    }
}
