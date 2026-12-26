package com.omcryfio.resource.repository;

import com.omcryfio.resource.domain.FileVersion;
import com.omcryfio.resource.domain.enums.FileVersionStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface FileVersionRepository extends JpaRepository<FileVersion, UUID> {
    Optional<FileVersion> findTopByResource_IdOrderByVersionNumberDesc(UUID resourceId);

    @Query("""
                SELECT coalesce(sum(fileVersion.encryptedSizeBytes),0)
                FROM FileVersion fileVersion
                WHERE fileVersion.resource.owner.id = :ownerAccountId
                AND fileVersion.status in :statuses
            """)
    long sumEncryptedBytesByOwnerAndStatusIn(@Param("ownerAccountId") UUID ownerAccountId, @Param("statuses") Collection<FileVersionStatus> statuses);

    Optional<FileVersion> findByIdAndResource_Owner_Id(UUID versionId, UUID ownerAccountId);

    Optional<FileVersion> findByResource_IdAndStatus(UUID resourceId, FileVersionStatus status);

    List<FileVersion> findByResource_IdInAndStatus(List<UUID> resourceId, FileVersionStatus status);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
                SELECT fileVersion
                FROM FileVersion  fileVersion
                WHERE fileVersion.id = :versionId
                AND fileVersion.resource.owner.id = :ownerAccountId
            """)
    Optional<FileVersion> findForUpdate(@Param("versionId") UUID versionId, @Param("ownerAccountId") UUID ownerAccountId);

    @Query("""
                SELECT fileVersion.id FROM FileVersion fileVersion
                WHERE fileVersion.status = :pendingStatus
                    AND fileVersion.uploadUrlExpiresAt <= :cutoff
                    AND fileVersion.lastClientActivityAt <= :cutoff
                    AND fileVersion.uploadUrlExpiryTracked = true
                ORDER BY fileVersion.uploadUrlExpiresAt ASC, fileVersion.id ASC
            """)
    List<UUID> findCleanupCandidates(
            @Param("pendingStatus") FileVersionStatus pendingStatus,
            @Param("cutoff") Instant cutoff,
            Pageable pageable
    );

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
                SELECT fileVersion FROM FileVersion fileVersion
                WHERE fileVersion.id = :versionId
            """)
    Optional<FileVersion> findForCleanup(
            @Param("versionId") UUID versionId
    );

    @Query("""
                SELECT fileVersion.id FROM FileVersion fileVersion
                WHERE fileVersion.status = :cleanupStatus
                AND fileVersion.uploadUrlExpiryTracked = true
                AND (
                    fileVersion.lastCleanupAttemptAt IS NULL 
                    OR 
                    fileVersion.lastCleanupAttemptAt <= :retryBefore
                )
                ORDER BY COALESCE(fileVersion.lastCleanupAttemptAt,fileVersion.uploadUrlExpiresAt), fileVersion.id 
            """)
    List<UUID> findDueCleanupAttempts(
            @Param("cleanupStatus") FileVersionStatus cleanupStatus,
            @Param("retryBefore") Instant retryBefore,
            Pageable pageable
    );

    boolean existsByResource_IdAndStatusIn(UUID resourceId, Collection<FileVersionStatus> statuses);

    @Query("""
                SELECT fileVersion.storageObjectKey FROM FileVersion fileVersion
                WHERE fileVersion.resource.id = :resourceId
            """)
    List<String> findStorageObjectKeysByResourceId(@Param("resourceId") UUID resourceId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
                SELECT fileVersion FROM FileVersion fileVersion
                WHERE fileVersion.id = :versionId
            """)
    Optional<FileVersion> findForVerificationResult(@Param("versionId") UUID versionId);

    @Query(value = """
                SELECT fileVersion.storageObjectKey FROM FileVersion fileVersion
                WHERE fileVersion.resource.owner.id = :ownerAccountId
            """)
    List<String> findStorageObjectKeysByOwnerId(@Param("ownerAccountId") UUID ownerAccountId);

    @Query(value = """
                SELECT fv.* FROM file_versions fv JOIN resources r ON r.id = fv.resource_id
                WHERE r.owner_account_id = :accountId
                    AND fv.status IN ('PENDING_UPLOAD', 'VERIFYING')
                ORDER BY  fv.id
                FOR UPDATE OF fv
            """, nativeQuery = true)
    List<FileVersion> findUnfinishedByOwnerForUpdate(@Param("accountId") UUID accountId);
}


