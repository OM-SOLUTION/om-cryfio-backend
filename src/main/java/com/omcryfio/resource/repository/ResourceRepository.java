package com.omcryfio.resource.repository;

import com.omcryfio.resource.domain.enums.FileVersionStatus;
import com.omcryfio.resource.domain.Resource;
import com.omcryfio.resource.domain.enums.ResourceType;
import org.springframework.data.domain.Slice;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import org.springframework.data.domain.Pageable;

import java.util.Optional;
import java.util.UUID;

@Repository
public interface ResourceRepository extends JpaRepository<Resource, UUID> {
    Optional<Resource> findByIdAndOwner_Id(UUID ressourceId, UUID ownerAccountId);

    @Query("""
                SELECT resource FROM Resource resource
                WHERE resource.owner.id = :ownerAccountId
                AND resource.parentFolder is null
                AND (
                    resource.resourceType = :folderType
                    or exists (
                        SELECT fileVersion.id
                        FROM FileVersion  fileVersion
                        WHERE fileVersion.resource = resource AND fileVersion.status = :activeStatus
                    )
                )
                ORDER BY resource.resourceType DESC ,lower(resource.name) ASC,resource.id ASC
            """)
    Slice<Resource> findVisibleRootResources(
            @Param("ownerAccountId") UUID ownerAccountId,
            @Param("folderType") ResourceType folderType,
            @Param("activeStatus") FileVersionStatus activeStatus,
            Pageable pageable
    );

    @Query("""
                SELECT  resource FROM Resource resource
                WHERE resource.owner.id = :ownerAccountId
                    AND resource.parentFolder.id = :parentFolderId
                    AND (
                        resource.resourceType = :folderType
                        OR exists (
                            SELECT fileVersion.id FROM FileVersion fileVersion
                            WHERE fileVersion.resource = resource
                            AND fileVersion.status = :activeStatus
                        )
                    )
                ORDER BY resource.resourceType DESC , lower(resource.name) ASC,resource.id ASC
            """)
    Slice<Resource> findVisibleChildren(
            @Param("ownerAccountId") UUID ownerAccountId,
            @Param("parentFolderId") UUID parentFolderId,
            @Param("folderType") ResourceType folderType,
            @Param("activeStatus") FileVersionStatus activeStatus,
            Pageable pageable
    );
}
