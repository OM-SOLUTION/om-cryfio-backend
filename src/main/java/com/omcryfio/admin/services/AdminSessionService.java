package com.omcryfio.admin.services;

import com.omcryfio.account.repository.AccountRepository;
import com.omcryfio.account.repository.AccountSessionRepository;
import com.omcryfio.audit.AuditAction;
import com.omcryfio.audit.AuditService;
import com.omcryfio.common.exception.ApiException;
import com.omcryfio.common.exception.ErrorCode;
import com.omcryfio.security.admin.AdminCaller;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;


@Service
@RequiredArgsConstructor
public class AdminSessionService {
    private final AccountRepository accountRepository;
    private final AccountSessionRepository accountSessionRepository;
    private final AuditService auditService;

    @Transactional
    public int revokeAllSessions(UUID accountId, AdminCaller caller) {
        accountRepository.findByIdForUpdate(accountId)
                .orElseThrow(() -> new ApiException(ErrorCode.RESOURCE_NOT_FOUND, "Account not found"));
        int revokedSessions = accountSessionRepository.revokeAllForAccount(
                accountId,
                Instant.now()
        );
        auditService.record(
                caller,
                AuditAction.ACCOUNT_SESSIONS_REVOKED,
                accountId,
                Map.of("revokedSessions", revokedSessions)
        );
        return revokedSessions;
    }
}
