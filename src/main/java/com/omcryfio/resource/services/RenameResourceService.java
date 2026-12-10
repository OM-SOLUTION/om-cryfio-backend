package com.omcryfio.resource.services;

import com.omcryfio.common.exception.ApiException;
import com.omcryfio.common.exception.ErrorCode;
import com.omcryfio.resource.domain.enums.FileVersionStatus;
import com.omcryfio.resource.domain.Resource;
import com.omcryfio.resource.domain.enums.ResourceType;
import com.omcryfio.resource.dto.RenameResourceRequest;
import com.omcryfio.resource.dto.RenameResourceResponse;
import com.omcryfio.resource.repository.FileVersionRepository;
import com.omcryfio.resource.repository.ResourceRepository;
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
        Resource resource = resourceRepository.findOwnedForUpdate(resourceId,accountId)
                .orElseThrow(() -> new ApiException(ErrorCode.RESOURCE_NOT_FOUND,"Resource was not found"));

        // A pending file should not be available for normal operations.
        if(resource.isInRecycleBin() || (resource.getResourceType() == ResourceType.FILE && fileVersionRepository.findByResource_IdAndStatus(resourceId, FileVersionStatus.ACTIVE).isEmpty())){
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
