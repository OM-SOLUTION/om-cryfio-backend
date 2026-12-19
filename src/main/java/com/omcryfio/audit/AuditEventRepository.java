package com.omcryfio.audit;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.UUID;

@Repository
public interface AuditEventRepository extends JpaRepository<AuditEvent, UUID> {
    @Modifying
    @Query("DELETE FROM AuditEvent e WHERE e.occurredAt < :cutoff")
    int deleteOlderThen(@Param("cutoff") Instant cutoff);

    @Query("""
                SELECT event FROM AuditEvent event
                WHERE (:action IS NULL OR event.action = :action)
                    AND (:keyName IS NULL OR event.keyName = :keyName)
                    AND (:actingUser IS NULL  OR event.actingUser = :actingUser)
                    AND (:targetAccountId IS NULL OR event.targetAccountId = :targetAccountId)
                    AND (:result IS NULL OR event.result = :result)
                    AND (:from IS NULL OR event.occurredAt >= :from)
                    AND (:to IS NULL OR event.occurredAt < :to)
            """)
    Page<AuditEvent> search(
            @Param("action") AuditAction action,
            @Param("keyName") String keyName,
            @Param("actingUser") String actingUser,
            @Param("targetAccountId") UUID targetAccountId,
            @Param("result") AuditResult result,
            @Param("from") Instant from,
            @Param("to") Instant to,
            Pageable pageable
    );
}
