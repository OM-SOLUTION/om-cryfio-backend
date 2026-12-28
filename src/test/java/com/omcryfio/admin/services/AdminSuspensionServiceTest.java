package com.omcryfio.admin.services;

import com.omcryfio.account.domain.Account;
import com.omcryfio.account.domain.enums.AccountStatus;
import com.omcryfio.account.repository.AccountRepository;
import com.omcryfio.account.repository.AccountSessionRepository;
import com.omcryfio.audit.AuditAction;
import com.omcryfio.audit.AuditService;
import com.omcryfio.common.exception.ApiException;
import com.omcryfio.common.exception.ErrorCode;
import com.omcryfio.resource.domain.FileVerificationJob;
import com.omcryfio.resource.domain.FileVersion;
import com.omcryfio.resource.domain.Resource;
import com.omcryfio.resource.domain.enums.FileVersionStatus;
import com.omcryfio.resource.domain.enums.VerificationJobStatus;
import com.omcryfio.resource.repository.FileVerificationJobRepository;
import com.omcryfio.resource.repository.FileVersionRepository;
import com.omcryfio.security.admin.AdminCaller;
import com.omcryfio.security.admin.AdminScope;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class AdminSuspensionServiceTest {

    private final AccountRepository accounts = mock(AccountRepository.class);
    private final AccountSessionRepository sessions = mock(AccountSessionRepository.class);
    private final AuditService audit = mock(AuditService.class);
    private final FileVerificationJobRepository jobs = mock(FileVerificationJobRepository.class);
    private final FileVersionRepository versions = mock(FileVersionRepository.class);
    private final AdminSuspensionService service =
            new AdminSuspensionService(accounts, sessions, audit, jobs, versions);

    private final AdminCaller caller =
            new AdminCaller("admin", Set.of(AdminScope.ACCOUNTS_SUSPEND), "alice", "req-1", "203.0.113.7");
    private final UUID accountId = UUID.randomUUID();
    private final Account account = Account.createPending("user@example.com");

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(account, "id", accountId);
        account.markEmailVerified(Instant.now());
        account.activate(Instant.now());
        when(accounts.findByIdForUpdate(accountId)).thenReturn(Optional.of(account));
    }

    @Test
    void suspendingRevokesSessionsAndIsAudited() {
        when(sessions.revokeAllForAccount(eq(accountId), any())).thenReturn(2);

        AdminSuspensionService.SuspensionResult result = service.suspend(accountId, "  abuse  ", caller);

        assertThat(result.status()).isEqualTo(AccountStatus.SUSPENDED);
        assertThat(result.deferred()).isFalse();
        assertThat(result.revokedSessions()).isEqualTo(2);
        verify(audit).record(caller, AuditAction.ACCOUNT_SUSPENDED, accountId,
                Map.of("reason", "abuse", "revokedSessions", 2, "cancelledUploads", 0));
    }

    @Test
    void suspendingCancelsUploadsAndTheirVerification() {
        FileVersion pending = pendingUpload();
        FileVersion verifying = pendingUpload();
        verifying.startVerification("etag");
        FileVerificationJob job = FileVerificationJob.create(verifying, Instant.now());
        when(versions.findUnfinishedByOwnerForUpdate(accountId)).thenReturn(List.of(pending, verifying));
        when(jobs.findUnfinishedByOwnerForUpdate(accountId)).thenReturn(List.of(job));

        service.suspend(accountId, "abuse", caller);

        assertThat(pending.getStatus()).isEqualTo(FileVersionStatus.CLEANUP_PENDING);
        assertThat(verifying.getStatus()).isEqualTo(FileVersionStatus.CLEANUP_PENDING);
        assertThat(job.getStatus()).isEqualTo(VerificationJobStatus.FAILED);
        verify(audit).record(caller, AuditAction.ACCOUNT_SUSPENDED, accountId,
                Map.of("reason", "abuse", "revokedSessions", 0, "cancelledUploads", 2));
    }

    @Test
    void suspendingDuringDeletionIsDeferred() {
        account.requestDeletion(Instant.now());

        AdminSuspensionService.SuspensionResult result = service.suspend(accountId, "abuse", caller);

        assertThat(result.deferred()).isTrue();
        assertThat(result.status()).isEqualTo(AccountStatus.DELETION_PENDING);
        verify(sessions, never()).revokeAllForAccount(any(), any());
        verify(audit).record(caller, AuditAction.ACCOUNT_SUSPENDED_DEFERRED, accountId,
                Map.of("reason", "abuse", "revokedSessions", 0, "cancelledUploads", 0));
    }

    @Test
    void suspendingTwiceIsAConflictAndChangesNothing() {
        account.requestSuspension();

        assertError(() -> service.suspend(accountId, "abuse", caller), ErrorCode.CONFLICT);

        verifyNoInteractions(sessions, versions, jobs, audit);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {" ", "line one\nline two"})
    void anInvalidReasonIsRefused(String reason) {
        assertError(() -> service.suspend(accountId, reason, caller), ErrorCode.VALIDATION_ERROR);

        assertThat(account.getStatus()).isEqualTo(AccountStatus.ACTIVE);
        verifyNoInteractions(audit);
    }

    @Test
    void theReasonIsLimitedToFiveHundredCharacters() {
        assertError(() -> service.suspend(accountId, "a".repeat(501), caller), ErrorCode.VALIDATION_ERROR);

        assertThat(service.suspend(accountId, "a".repeat(500), caller).status()).isEqualTo(AccountStatus.SUSPENDED);
    }

    @Test
    void clearingASuspensionReactivatesTheAccount() {
        account.requestSuspension();

        AdminSuspensionService.SuspensionResult result = service.clearSuspension(accountId, caller);

        assertThat(result.status()).isEqualTo(AccountStatus.ACTIVE);
        assertThat(result.deferred()).isFalse();
        verify(audit).record(caller, AuditAction.ACCOUNT_SUSPENSION_CLEARED, accountId, Map.of("deferred", false));
    }

    @Test
    void clearingADeferredSuspensionKeepsTheDeletion() {
        account.requestDeletion(Instant.now());
        account.requestSuspension();

        AdminSuspensionService.SuspensionResult result = service.clearSuspension(accountId, caller);

        assertThat(result.status()).isEqualTo(AccountStatus.DELETION_PENDING);
        assertThat(result.deferred()).isTrue();
        assertThat(account.isSuspendOnReactivation()).isFalse();
        verify(audit).record(caller, AuditAction.ACCOUNT_SUSPENSION_CLEARED, accountId, Map.of("deferred", true));
    }

    @Test
    void clearingWithoutASuspensionIsAConflict() {
        assertError(() -> service.clearSuspension(accountId, caller), ErrorCode.CONFLICT);
        verifyNoInteractions(audit);
    }

    @Test
    void anUnknownAccountIsNotFound() {
        assertError(() -> service.suspend(UUID.randomUUID(), "abuse", caller), ErrorCode.RESOURCE_NOT_FOUND);
        assertError(() -> service.clearSuspension(UUID.randomUUID(), caller), ErrorCode.RESOURCE_NOT_FOUND);
        verifyNoInteractions(audit);
    }

    private FileVersion pendingUpload() {
        Resource file = Resource.createFile(account, account, null, "report.pdf", "pdf");
        return FileVersion.createPending(file, 1, "objects/" + UUID.randomUUID(), Instant.now().plusSeconds(60),
                10, 20, new byte[32], 1, account);
    }

    private static void assertError(ThrowingCallable call, ErrorCode expected) {
        assertThatThrownBy(call).isInstanceOfSatisfying(ApiException.class,
                exception -> assertThat(exception.getErrorCode()).isEqualTo(expected));
    }
}
