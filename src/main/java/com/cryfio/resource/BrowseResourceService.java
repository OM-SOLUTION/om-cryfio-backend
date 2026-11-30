package com.cryfio.resource;

import com.cryfio.common.exception.ApiException;
import com.cryfio.common.exception.ErrorCode;
import com.cryfio.resource.domain.FileVersion;
import com.cryfio.resource.domain.FileVersionStatus;
import com.cryfio.resource.domain.Resource;
import com.cryfio.resource.domain.ResourceType;
import com.cryfio.resource.dto.BrowseResourceResponse;
import com.cryfio.resource.repository.FileVersionRepository;
import com.cryfio.resource.repository.ResourceRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class BrowseResourceService {
    private final ResourceRepository resourceRepository;
    private final FileVersionRepository fileVersionRepository;

    @Transactional(readOnly = true)
    public List<BrowseResourceResponse> browse(UUID accountId,UUID parentFolderId){
        List<Resource> resources;
        if(parentFolderId == null){
            resources = resourceRepository.findVisibleRootResources(accountId, ResourceType.FOLDER, FileVersionStatus.ACTIVE);
        }else {
            Resource parentFolder = resourceRepository.findByIdAndOwner_Id(parentFolderId,accountId)
                    .orElseThrow(() -> new ApiException(ErrorCode.RESOURCE_NOT_FOUND,"Folder was not found"));
            if(parentFolder.getResourceType() != ResourceType.FOLDER){
                throw new ApiException(ErrorCode.INVALID_REQUEST,"The parent resource must be a folder");
            }
            resources = resourceRepository.findVisibleChildren(accountId,parentFolderId,ResourceType.FOLDER,FileVersionStatus.ACTIVE);
        }
        List<UUID> fileIds = resources.stream()
                .filter(resource -> resource.getResourceType() == ResourceType.FILE)
                .map(Resource::getId)
                .toList();
        Map<UUID, FileVersion> activeVersionsByResourceId = fileVersionRepository.findByResource_IdInAndStatus(fileIds,FileVersionStatus.ACTIVE)
                .stream()
                .collect(Collectors.toMap(version -> version.getResource().getId(), Function.identity()));

        return resources.stream()
                .map(resource -> toResponse(resource,activeVersionsByResourceId.get(resource.getId())))
                .toList();

    }

    private BrowseResourceResponse toResponse(Resource resource,FileVersion activeVersion){
        return new BrowseResourceResponse(
                resource.getId(),
                resource.getResourceType(),
                resource.getName(),
                resource.getFileExtension(),
                activeVersion == null ? null : activeVersion.getPlaintextSizeBytes(),
                activeVersion == null ? null : activeVersion.getEncryptedSizeBytes(),
                resource.getCreatedAt(),
                resource.getUpdatedAt()
        );
    }
}
