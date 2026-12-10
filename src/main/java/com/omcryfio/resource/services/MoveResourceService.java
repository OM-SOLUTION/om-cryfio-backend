package com.omcryfio.resource.services;

import com.omcryfio.account.domain.Account;
import com.omcryfio.account.repository.AccountRepository;
import com.omcryfio.common.exception.ApiException;
import com.omcryfio.common.exception.ErrorCode;
import com.omcryfio.resource.domain.enums.FileVersionStatus;
import com.omcryfio.resource.domain.Resource;
import com.omcryfio.resource.domain.enums.ResourceType;
import com.omcryfio.resource.dto.MoveResourceRequest;
import com.omcryfio.resource.dto.MoveResourceResponse;
import com.omcryfio.resource.repository.FileVersionRepository;
import com.omcryfio.resource.repository.ResourceRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class MoveResourceService {
    private final AccountRepository accountRepository;
    private final ResourceRepository resourceRepository;
    private final FileVersionRepository fileVersionRepository;

    @Transactional
    public MoveResourceResponse move(UUID accountId, UUID resourceId, MoveResourceRequest request){
        Account owner = accountRepository.findByIdForUpdate(accountId)
                .orElseThrow(() -> new ApiException(ErrorCode.UNAUTHORIZED));
        Resource resource = resourceRepository.findOwnedForUpdate(resourceId,accountId)
                .orElseThrow(() -> new ApiException(ErrorCode.RESOURCE_NOT_FOUND,"Resource was not found"));

        if(resource.isInRecycleBin() || (resource.getResourceType() == ResourceType.FILE && fileVersionRepository.findByResource_IdAndStatus(resourceId, FileVersionStatus.ACTIVE).isEmpty())){
            throw new ApiException(ErrorCode.RESOURCE_NOT_FOUND, "Resource was not found");
        }
        Resource destination = findDestination(accountId,request.parentFolderId());
        if(resource.getResourceType() == ResourceType.FOLDER){
            checkFolderHierarchy(resource,destination);
        }
        resource.moveTo(destination,owner);
        resourceRepository.saveAndFlush(resource);
        return new MoveResourceResponse(
                resource.getId(),
                destination == null ? null : destination.getId(),
                resource.getUpdatedAt()
        );
    }




    private Resource findDestination(UUID accountId,UUID parentFolderId){
        if(parentFolderId == null)
            return null;
        Resource destination = resourceRepository.findByIdAndOwner_Id(parentFolderId,accountId)
                .orElseThrow(() -> new ApiException(ErrorCode.RESOURCE_NOT_FOUND,"Destination folder was not found"));

        if(destination.getResourceType() != ResourceType.FOLDER){
            throw new ApiException(ErrorCode.INVALID_REQUEST, "Destination must be a folder");
        }
        return destination;
    }

    private void checkFolderHierarchy(Resource folder,Resource destination){
        Set<UUID> visited = new HashSet<>();
        Resource current = destination;
        while (current != null){
            if(current.getId().equals(folder.getId())){
                throw new ApiException(ErrorCode.INVALID_REQUEST,"A folder cannot be moved into itself or its descendant");
            }
            if(!visited.add(current.getId())){
                throw new IllegalArgumentException("Existing folder hierarchy contains a cycle");
            }
            current = current.getParentFolder();
        }
    }
}
