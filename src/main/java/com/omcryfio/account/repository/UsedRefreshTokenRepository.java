package com.omcryfio.account.repository;

import com.omcryfio.account.domain.UsedRefreshToken;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface UsedRefreshTokenRepository extends JpaRepository<UsedRefreshToken, UUID>{
    Optional<UsedRefreshToken> findByTokenHash(byte[] tokenHash);
    @Modifying
    @Query("""
                DELETE FROM UsedRefreshToken token WHERE token.session.expiresAt <= :now
            """)
    int deleteForExpiredSessions(@Param("now")Instant now);
}
