package com.omcryfio.account.repository;

import com.omcryfio.account.domain.AccountEmailVerification;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.UUID;

@Repository
public interface AccountEmailVerificationRepository extends JpaRepository<AccountEmailVerification, UUID>{
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
    SELECT verification FROM AccountEmailVerification verification
    WHERE verification.accountId = :accountId
    """)
    Optional<AccountEmailVerification> findForUpdate(@Param("accountId") UUID accountId);
}
