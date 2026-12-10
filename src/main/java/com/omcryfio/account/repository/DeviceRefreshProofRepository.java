package com.omcryfio.account.repository;

import com.omcryfio.account.domain.DeviceRefreshProof;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.UUID;

@Repository
public interface DeviceRefreshProofRepository extends JpaRepository<DeviceRefreshProof, UUID> {
    @Modifying
    @Query(value = """
                INSERT INTO device_refresh_proofs (id, session_id,proof_id,valid_until)
                VALUES (:id, :sessionId, :proofId, :validUntil)
                ON CONFLICT (session_id,proof_id) DO NOTHING
            """,nativeQuery = true)
    int recordIfNew(
            @Param("id") UUID id,
            @Param("sessionId") UUID sessionId,
            @Param("proofId") String proofId,
            @Param("validUntil") Instant validUntil
    );

    @Modifying
    @Query("""
                DELETE FROM DeviceRefreshProof proof WHERE proof.validUntil <= :now
            """)
    int deleteExpired(@Param("now") Instant now);
}
