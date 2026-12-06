package com.omcryfio.account.domain;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

@Getter
@Entity
@Table(name = "used_refresh_tokens")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class UsedRefreshToken {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @Column(name = "token_hash", nullable = false, unique = true)
    private byte[] tokenHash;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "session_id", nullable = false)
    private AccountSession session;

    @Column(name = "used_at", nullable = false)
    private Instant usedAt;

    private UsedRefreshToken(
            byte[] tokenHash,
            AccountSession session,
            Instant usedAt
    ) {
        if (tokenHash == null || tokenHash.length != 32) {
            throw new IllegalArgumentException("Token hash must contain exactly 32 bytes");
        }

        this.tokenHash = tokenHash.clone();
        this.session = Objects.requireNonNull(session, "Session is required");
        this.usedAt = Objects.requireNonNull(usedAt, "Used time is required");
    }

    public static UsedRefreshToken create(
            byte[] tokenHash,
            AccountSession session,
            Instant usedAt
    ) {
        return new UsedRefreshToken(tokenHash, session, usedAt);
    }
}
