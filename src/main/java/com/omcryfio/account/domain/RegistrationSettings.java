package com.omcryfio.account.domain;


import com.omcryfio.account.domain.enums.RegistrationMode;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.util.Objects;

@Getter
@Entity
@Table(name = "registration_settings")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class RegistrationSettings {
    public static final short SINGLETON_ID = 1;

    @Id
    @Column(name = "id", nullable = false, updatable = false)
    private short id;

    @Enumerated(EnumType.STRING)
    @Column(name = "mode", nullable = false, length = 16)
    private RegistrationMode mode;

    @Column(name = "invite_code", length = 64)
    private String inviteCode;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Version
    @Column(name = "lock_version", nullable = false)
    private long lockVersion;

    public void changeMode(RegistrationMode mode) {
        this.mode = Objects.requireNonNull(mode, "Registration mode is required");
    }

    public void changeInviteCode(String inviteCode) {
        this.inviteCode = Objects.requireNonNull(inviteCode, "Invite code is required");
    }

    @PreUpdate
    private void onUpdate() {
        this.updatedAt = Instant.now();
    }
}
