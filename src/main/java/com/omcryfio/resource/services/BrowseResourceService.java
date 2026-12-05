package com.omcryfio.resource.services;

import com.omcryfio.common.exception.ApiException;
import com.omcryfio.common.exception.ErrorCode;
import com.omcryfio.resource.domain.FileVersion;
import com.omcryfio.resource.domain.enums.FileVersionStatus;
import com.omcryfio.resource.domain.Resource;
import com.omcryfio.resource.domain.enums.ResourceType;
import com.omcryfio.resource.dto.BrowseResourceResponse;
import com.omcryfio.resource.repository.FileVersionRepository;
import com.omcryfio.resource.repository.ResourceRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Slice;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.data.domain.Pageable;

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
    public Slice<BrowseResourceResponse> browse(UUID accountId, UUID parentFolderId, int page, int size) {
        if (page < 0) {
            throw new ApiException(ErrorCode.INVALID_REQUEST, "Page cannot be negative");
        }

        if (size < 1 || size > 100) {
            throw new ApiException(ErrorCode.INVALID_REQUEST, "Size must be between 1 and 100");
        }
        if ((long) page * size > Integer.MAX_VALUE) {
            throw new ApiException(ErrorCode.INVALID_REQUEST, "Request page is too large");
        }
        Pageable pageable = PageRequest.of(page, size);
        Slice<Resource> resources;

        if (parentFolderId == null) {
            resources = resourceRepository.findVisibleRootResources(
                    accountId,
                    ResourceType.FOLDER,
                    FileVersionStatus.ACTIVE,
                    pageable
            );
        } else {
            Resource parentFolder = resourceRepository.findByIdAndOwner_Id(
                    parentFolderId,
                    accountId
            ).orElseThrow(() -> new ApiException(ErrorCode.RESOURCE_NOT_FOUND, "Folder was not found"));

            if (parentFolder.getResourceType() != ResourceType.FOLDER) {
                throw new ApiException(ErrorCode.INVALID_REQUEST, "The parent resource must be a folder");
            }

            resources = resourceRepository.findVisibleChildren(accountId,
                    parentFolderId,
                    ResourceType.FOLDER,
                    FileVersionStatus.ACTIVE,
                    pageable
            );
        }
        List<UUID> fileIds = resources.stream()
                .filter(resource -> resource.getResourceType() == ResourceType.FILE)
                .map(Resource::getId)
                .toList();

        Map<UUID, FileVersion> activeVersionsByResourceId;

        if (fileIds.isEmpty()) {
            activeVersionsByResourceId = Map.of();
        } else {
            activeVersionsByResourceId = fileVersionRepository
                    .findByResource_IdInAndStatus(fileIds, FileVersionStatus.ACTIVE)
                    .stream()
                    .collect(Collectors.toMap(
                            version -> version.getResource().getId(), Function.identity()
                    ));
        }

        return resources.map(
                resource -> toResponse(resource, activeVersionsByResourceId.get(resource.getId()))
                );

    }

    private BrowseResourceResponse toResponse(Resource resource, FileVersion activeVersion) {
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
