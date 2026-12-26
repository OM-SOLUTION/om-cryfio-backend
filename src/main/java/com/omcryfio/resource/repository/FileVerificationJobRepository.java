package com.omcryfio.resource.repository;

import com.omcryfio.resource.domain.FileVerificationJob;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import org.springframework.data.domain.Pageable;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface FileVerificationJobRepository extends JpaRepository<FileVerificationJob, UUID> {
    Optional<FileVerificationJob> findByFileVersion_Id(UUID fileVersionId);

    @Query("""
                SELECT job.id FROM FileVerificationJob job
                WHERE 
                    (job.status = VerificationJobStatus.PENDING AND job.nextAttemptAt <= :now)
                    OR 
                    (job.status = VerificationJobStatus.IN_PROGRESS AND job.claimExpiresAt <= :now)
                ORDER BY  COALESCE(job.claimExpiresAt,job.nextAttemptAt) ASC ,job.id ASC 
            """)
    List<UUID> findDueJobs(@Param("now") Instant now, Pageable pageable);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
                SELECT job FROM FileVerificationJob job
                WHERE job.id = :jobId
            """)
    Optional<FileVerificationJob> findForUpdate(@Param("jobId") UUID jobId);

    @Query(value = """
                SELECT j.* FROM file_verification_jobs j JOIN file_versions fv ON fv.id = j.file_version_id
                JOIN  resources r ON r.id = fv.resource_id
                WHERE r.owner_account_id = :accountId 
                    AND j.status IN ('PENDING','IN_PROGRESS')
                ORDER BY j.id
                FOR UPDATE OF j
            """,nativeQuery = true)
    List<FileVerificationJob> findUnfinishedByOwnerForUpdate(@Param("accountId") UUID accountId);
}
