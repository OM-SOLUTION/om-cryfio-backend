package com.omcryfio.account.repository;

import com.omcryfio.account.domain.Account;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.repository.query.Param;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.time.Instant;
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
            """,nativeQuery = true)
    int deleteExpiredPendingAccountByEmail(
            @Param("email") String email,
            @Param("cutoff") Instant cutoff
    );


}
