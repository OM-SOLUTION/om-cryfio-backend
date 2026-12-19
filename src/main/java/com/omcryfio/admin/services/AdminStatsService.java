package com.omcryfio.admin.services;

import com.omcryfio.account.domain.enums.AccountStatus;
import com.omcryfio.account.repository.AccountRepository;
import com.omcryfio.account.repository.AccountSessionRepository;
import com.omcryfio.admin.dto.AdminStatsResponse;
import com.omcryfio.resource.domain.enums.FileVersionStatus;
import com.omcryfio.resource.repository.FileVersionRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.util.EnumMap;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class AdminStatsService {
    private static final Duration WEEK = Duration.ofDays(7);
    private static final Duration MONTH = Duration.ofDays(30);

    private final AccountRepository accountRepository;
    private final AccountSessionRepository accountSessionRepository;
    private final FileVersionRepository fileVersionRepository;

    @Transactional(readOnly = true)
    public AdminStatsResponse getStats() {
        Instant now = Instant.now();
        Map<AccountStatus, Long> byStatus = new EnumMap<>(AccountStatus.class);
        for (AccountStatus status : AccountStatus.values()) {
            byStatus.put(status, 0L);
        }
        accountRepository.countGroupedByStatus()
                .forEach(row -> byStatus.put(row.getStatus(), row.getTotal()));
        return new AdminStatsResponse(
                byStatus,
                accountRepository.countByActivatedAtGreaterThanEqual(now.minus(WEEK)),
                accountRepository.countByActivatedAtGreaterThanEqual(now.minus(MONTH)),
                accountSessionRepository.countDistinctAccountsActiveSince(now.minus(WEEK)),
                fileVersionRepository.sumEncryptedBytesByStatusIn(FileVersionStatus.COUNTED_IN_QUOTA),
                now
        );

    }
}
