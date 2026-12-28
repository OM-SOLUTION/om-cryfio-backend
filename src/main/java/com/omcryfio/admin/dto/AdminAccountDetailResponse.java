package com.omcryfio.admin.dto;

import com.omcryfio.account.domain.Account;
import com.omcryfio.account.domain.AccountProfile;
import com.omcryfio.account.domain.AccountSession;
import com.omcryfio.account.domain.enums.AccountStatus;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record AdminAccountDetailResponse(
        UUID id,
        String email,
        AccountStatus status,
        boolean suspendOnReactivation,
        String firstName,
        String lastName,
        String username,
        long quotaBytes,
        long usedBytes,
        Instant createdAt,
        Instant emailVerifiedAt,
        Instant activatedAt,
        Instant lastLoginAt,
        Instant deletionRequestedAt,
        Instant purgeScheduledAt,
        int activeSessionCount,
        List<Session> activeSessions
) {
    public static AdminAccountDetailResponse from(
            Account account,
            AccountProfile profile,
            long usedBytes,
            List<Session> sessions
    ) {
        return new AdminAccountDetailResponse(
                account.getId(),
                account.getEmail(),
                account.getStatus(),
                account.isSuspendOnReactivation(),
                profile == null ? null : profile.getFirstName(),
                profile == null ? null : profile.getLastName(),
                profile == null ? null : profile.getUsername(),
                account.getQuotaBytes(),
                usedBytes,
                account.getCreatedAt(),
                account.getEmailVerifiedAt(),
                account.getActivatedAt(),
                account.getLastLoginAt(),
                account.getDeletionRequestedAt(),
                account.getPurgeScheduledAt(),
                sessions.size(),
                sessions
        );
    }

    public record Session(
            UUID id,
            String deviceName,
            Instant createdAt,
            Instant lastActivityAt,
            Instant expiresAt
    ) {
        public static Session from(AccountSession session) {
            return new Session(
                    session.getId(),
                    session.getDeviceName(),
                    session.getCreatedAt(),
                    session.getLastActivityAt(),
                    session.getExpiresAt()
            );
        }
    }
}
