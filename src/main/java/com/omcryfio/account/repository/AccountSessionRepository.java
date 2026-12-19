package com.omcryfio.account.repository;

import com.omcryfio.account.domain.AccountSession;
import com.omcryfio.account.domain.enums.AccountStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface AccountSessionRepository extends JpaRepository<AccountSession, UUID> {
    Optional<AccountSession> findByRefreshTokenHash(byte[] refreshTokenHash);

    List<AccountSession> findAllByAccount_IdAndRevokedAtIsNullOrderByLastActivityAtDesc(UUID accountId);

    List<AccountSession> findAllByAccount_IdAndRevokedAtIsNullAndExpiresAtAfterOrderByLastActivityAtDesc(UUID accountId, Instant now);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
                SELECT session FROM AccountSession  session
                JOIN FETCH session.account
                WHERE session.refreshTokenHash = :refreshTokenHash
            """)
    Optional<AccountSession> findByRefreshTokenHashForUpdate(@Param("refreshTokenHash") byte[] refreshTokenHash);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<AccountSession> findByIdAndAccount_Id(UUID sessionId, UUID accountId);

    @Transactional(readOnly = true)
    boolean existsAccountByIdAndAccount_IdAndAccount_StatusAndRevokedAtIsNullAndExpiresAtAfter(
            UUID sessionId,
            UUID accountId,
            AccountStatus status,
            Instant now
    );

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
                SELECT session FROM AccountSession session WHERE session.id = :sessionId
            """)
    Optional<AccountSession> findByIdForUpdate(@Param("sessionId") UUID sessionId);

    @Modifying
    @Query("""
                DELETE FROM AccountSession session 
                WHERE session.expiresAt <= :cutoff OR session.revokedAt <= :cutoff
            """)
    int deleteEndedBefore(@Param("cutoff") Instant cutoff);

    @Modifying
    @Query("""
                UPDATE AccountSession session SET session.revokedAt = :now
                WHERE session.account.id = :accountId AND session.revokedAt IS NULL 
            """)
    int revokeAllForAccount(@Param("accountId") UUID accountId, @Param("now") Instant now);

    @Query("""
                SELECT COUNT(DISTINCT  session.account.id) FROM AccountSession  session
                WHERE  session.lastActivityAt >= :since
            """)
    long countDistinctAccountsActiveSince(@Param("since") Instant since);
}
