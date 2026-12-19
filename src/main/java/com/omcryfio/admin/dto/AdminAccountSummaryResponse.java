package com.omcryfio.admin.dto;

import com.omcryfio.account.domain.Account;
import com.omcryfio.account.domain.enums.AccountStatus;

import java.time.Instant;
import java.util.UUID;

public record AdminAccountSummaryResponse(
        UUID id,
        String email,
        AccountStatus status,
        long quotaBytes,
        Instant createdAt,
        Instant activatedAt,
        Instant lastLoginAt,
        Instant purgeScheduledAt
) {
    public static AdminAccountSummaryResponse from(Account account){
        return new AdminAccountSummaryResponse(
                account.getId(),
                account.getEmail(),
                account.getStatus(),
                account.getQuotaBytes(),
                account.getCreatedAt(),
                account.getActivatedAt(),
                account.getLastLoginAt(),
                account.getPurgeScheduledAt()
        );
    }
}
