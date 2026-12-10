package com.omcryfio.account.domain;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.util.UUID;

@Getter
@Entity
@Table(name = "device_refresh_proofs")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class DeviceRefreshProof {
    @Id
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "session_id", nullable = false)
    private AccountSession session;

    @Column(name = "proof_id", nullable = false, length = 128)
    private String proofId;

    @Column(name = "valid_until", nullable = false)
    private Instant validUntil;
}
