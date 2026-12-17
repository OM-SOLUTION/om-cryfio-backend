package com.omcryfio.resource.repository;

import com.omcryfio.resource.domain.Resource;
import com.omcryfio.resource.domain.enums.FileVersionStatus;
import com.omcryfio.resource.domain.enums.ResourceType;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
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
                    AND resource.deletedAt IS NULL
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
                    AND resource.deletedAt IS NULL
                ORDER BY resource.resourceType DESC , lower(resource.name) ASC,resource.id ASC
            """)
    Slice<Resource> findVisibleChildren(
            @Param("ownerAccountId") UUID ownerAccountId,
            @Param("parentFolderId") UUID parentFolderId,
            @Param("folderType") ResourceType folderType,
            @Param("activeStatus") FileVersionStatus activeStatus,
            Pageable pageable
    );

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
                SELECT resource FROM Resource resource
                WHERE  resource.id = :resourceId 
                    AND resource.owner.id = :ownerAccountId
            """)
    Optional<Resource> findOwnedForUpdate(
            @Param("resourceId") UUID resourceId,
            @Param("ownerAccountId") UUID ownerAccountId
    );

    @Query("""
                SELECT resource FROM Resource resource
                WHERE resource.owner.id = :ownerAccountId 
                    AND resource.deletedAt IS NOT NULL 
                    AND resource.purgeStartedAt IS NULL 
                ORDER BY resource.deletedAt DESC ,resource.id ASC 
            """)
    Slice<Resource> findRecycleBinFiles(
            @Param("ownerAccountId") UUID ownerAccountId,
            Pageable pageable
    );

    @Query("""
                SELECT resource.id FROM Resource resource
                WHERE resource.deletedAt <= :cutoff
                    AND resource.purgeStartedAt IS NULL
                    AND NOT EXISTS (
                        SELECT version.id FROM FileVersion version
                        WHERE  version.resource = resource 
                            AND version.status IN :blockedStatuses 
                    )
                ORDER BY resource.deletedAt ASC, resource.id ASC 
            """)
    List<UUID> findPurgeCandidates(
            @Param("cutoff") Instant cutoff,
            @Param("blockedStatuses") Collection<FileVersionStatus> blockedStatuses,
            Pageable pageable
    );

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
                SELECT resource FROM Resource resource
                WHERE resource.id = :resourceId
            """)
    Optional<Resource> findForPurge(@Param("resourceId") UUID resourceId);


    @Query("""
                SELECT resource.id FROM Resource resource
                WHERE resource.purgeStartedAt IS NOT NULL 
                    AND (
                        resource.purgeLastAttemptAt IS NULL  OR resource.purgeLastAttemptAt <= :retryBefore
                    )
                ORDER BY COALESCE(resource.purgeLastAttemptAt,resource.purgeStartedAt) ASC ,resource.id ASC
            """)
    List<UUID> findDuePurgeAttempts(
            @Param("retryBefore") Instant retryBefore,
            Pageable pageable
    );

    @Modifying
    @Query(value = "UPDATE resources SET parent_Folder_id = NULL WHERE owner_account_id = :ownerAccountId", nativeQuery = true)
    int detachAllByOwner(@Param("ownerAccountId") UUID ownerAccountId);

    @Modifying
    @Query(value = "DELETE FROM resources WHERE owner_account_id = :ownerAccountId", nativeQuery = true)
    int deleteAllByOwner(@Param("ownerAccountId") UUID accountId);

}