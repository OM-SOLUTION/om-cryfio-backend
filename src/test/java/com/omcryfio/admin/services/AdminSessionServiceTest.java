package com.omcryfio.admin.services;

import com.omcryfio.account.domain.Account;
import com.omcryfio.account.repository.AccountRepository;
import com.omcryfio.account.repository.AccountSessionRepository;
import com.omcryfio.audit.AuditAction;
import com.omcryfio.audit.AuditService;
import com.omcryfio.common.exception.ApiException;
import com.omcryfio.common.exception.ErrorCode;
import com.omcryfio.security.admin.AdminCaller;
import com.omcryfio.security.admin.AdminScope;
import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class AdminSessionServiceTest {

    private final AccountRepository accounts = mock(AccountRepository.class);
    private final AccountSessionRepository sessions = mock(AccountSessionRepository.class);
    private final AuditService audit = mock(AuditService.class);
    private final AdminSessionService service = new AdminSessionService(accounts, sessions, audit);

    private final AdminCaller caller =
            new AdminCaller("admin", Set.of(AdminScope.ACCOUNTS_SUSPEND), "alice", "req-1", "203.0.113.7");
    private final UUID accountId = UUID.randomUUID();

    @Test
    void revokesEverySessionAndRecordsHowMany() {
        when(accounts.findByIdForUpdate(accountId))
                .thenReturn(Optional.of(Account.createPending("user@example.com")));
        when(sessions.revokeAllForAccount(eq(accountId), any())).thenReturn(3);

        assertThat(service.revokeAllSessions(accountId, caller)).isEqualTo(3);

        verify(audit).record(caller, AuditAction.ACCOUNT_SESSIONS_REVOKED, accountId, Map.of("revokedSessions", 3));
    }

    @Test
    void anUnknownAccountIsNotFound() {
        assertThatThrownBy(() -> service.revokeAllSessions(accountId, caller))
                .isInstanceOfSatisfying(ApiException.class,
                        exception -> assertThat(exception.getErrorCode()).isEqualTo(ErrorCode.RESOURCE_NOT_FOUND));
        verifyNoInteractions(sessions, audit);
    }
}
