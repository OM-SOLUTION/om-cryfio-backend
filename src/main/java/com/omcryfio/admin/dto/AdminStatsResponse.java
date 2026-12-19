package com.omcryfio.admin.dto;

import com.omcryfio.account.domain.enums.AccountStatus;

import java.time.Instant;
import java.util.Map;

public record AdminStatsResponse(
        Map<AccountStatus,Long> accountStatusLongMap,
        long newAccountsLast7Days,
        long newAccountsLast30Days,
        long activeUsersLast7Days,
        long totalUsedBytes,
        Instant generatedAt
) {}


