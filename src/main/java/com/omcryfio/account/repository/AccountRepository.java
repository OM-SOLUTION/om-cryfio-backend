package com.omcryfio.account.repository;

import com.omcryfio.account.domain.Account;
import com.omcryfio.account.domain.enums.AccountStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface AccountRepository extends JpaRepository<Account, UUID> {
    Optional<Account> findByEmail(String email);

    boolean existsByEmail(String email);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
                SELECT  account FROM Account account
                where account.id = :accountId
            """)
    Optional<Account> findByIdForUpdate(@Param("accountId") UUID accountId);

    @Modifying
    @Query(value = """
                DELETE FROM accounts WHERE status = 'PENDING_REGISTRATION' AND COALESCE(email_verified_at,created_at) <= :cutoff
            """, nativeQuery = true)
    int deleteExpiredPendingAccounts(@Param("cutoff") Instant cutoff);

    @Modifying
    @Query(value = """
                DELETE FROM accounts WHERE email = :email AND status = 'PENDING_REGISTRATION' AND COALESCE(email_verified_at,created_at) <= :cutoff
            """, nativeQuery = true)
    int deleteExpiredPendingAccountByEmail(
            @Param("email") String email,
            @Param("cutoff") Instant cutoff
    );

    @Query(value = """
                SELECT id FROM accounts
                WHERE  status = 'DELETION_PENDING' AND purge_scheduled_at <= :now
                ORDER BY purge_scheduled_at
                LIMIT :limit
            """, nativeQuery = true)
    List<UUID> findDueForPurge(@Param("now") Instant now, @Param("limit") int limit);

    @Query("""
                SELECT account FROM Account account 
                WHERE (:status IS NULL OR account.status = :status)
                AND (:emailPattern IS NULL OR account.email LIKE :emailPattern ESCAPE '\\')
            """)
    Page<Account> searchForAdmin(
            @Param("status") AccountStatus status,
            @Param("emailPattern") String emailPattern,
            Pageable pageable
    );

    @Modifying
    @Query(value = "UPDATE accounts SET last_login_at = :loggedInAt WHERE id = :accountId", nativeQuery = true)
    int updateLastLoginAt(
            @Param("accountId") UUID accountId,
            @Param("loggedInAt") Instant loggedInAt
    );
    interface StatusCode{
        AccountStatus getStatus();
            long getTotal();
    }
    @Query("SELECT account.status AS status, COUNT(account) AS total FROM Account account GROUP BY account.status")
    List<StatusCode> countGroupedByStatus();

    long countByActivatedAtGreaterThanEqual(Instant since);

}
