package com.omcryfio.admin;

import com.omcryfio.account.domain.enums.AccountStatus;
import com.omcryfio.admin.AdminAccountController.SuspendAccountRequest;
import com.omcryfio.admin.services.AdminAccountService;
import com.omcryfio.admin.services.AdminSessionService;
import com.omcryfio.admin.services.AdminSuspensionService;
import com.omcryfio.admin.services.AdminSuspensionService.SuspensionResult;
import com.omcryfio.common.exception.ApiException;
import com.omcryfio.common.exception.ErrorCode;
import com.omcryfio.security.AdminKeyVerifier;
import com.omcryfio.security.admin.AdminCaller;
import com.omcryfio.security.admin.AdminKeys;
import com.omcryfio.security.admin.AdminScope;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

import java.util.EnumSet;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class AdminAccountControllerTest {

    private final AdminAccountService accounts = mock(AdminAccountService.class);
    private final AdminSessionService sessions = mock(AdminSessionService.class);
    private final AdminSuspensionService suspensions = mock(AdminSuspensionService.class);
    private final AdminAccountController controller =
            new AdminAccountController(AdminKeys.verifier(), accounts, sessions, suspensions);
    private final AdminCaller admin = caller(Set.of(AdminScope.ACCOUNTS_SUSPEND));
    private final UUID accountId = UUID.randomUUID();

    @Test
    void accountActionsNeedTheSuspendScope() {
        MockHttpServletRequest request =
                requestFrom(caller(EnumSet.complementOf(EnumSet.of(AdminScope.ACCOUNTS_SUSPEND))));

        assertForbidden(() -> controller.revokeSessions(request, accountId));
        assertForbidden(() -> controller.suspendAccount(request, accountId, new SuspendAccountRequest("abuse")));
        assertForbidden(() -> controller.clearSuspension(request, accountId));
        verifyNoInteractions(sessions, suspensions);
    }

    @Test
    void anImmediateSuspensionReturnsOk() {
        when(suspensions.suspend(accountId, "abuse", admin))
                .thenReturn(new SuspensionResult(AccountStatus.SUSPENDED, false, 2));

        var response = controller.suspendAccount(requestFrom(admin), accountId, new SuspendAccountRequest("abuse"));

        assertThat(response.getStatusCode().value()).isEqualTo(200);
        assertThat(response.getHeaders().getCacheControl()).isEqualTo("no-store");
        assertThat(response.getBody().code()).isEqualTo("ACCOUNT_SUSPENDED");
        assertThat(response.getBody().data().revokedSessions()).isEqualTo(2);
    }

    @Test
    void aDeferredSuspensionReturnsAccepted() {
        when(suspensions.suspend(accountId, "abuse", admin))
                .thenReturn(new SuspensionResult(AccountStatus.DELETION_PENDING, true, 0));

        var response = controller.suspendAccount(requestFrom(admin), accountId, new SuspendAccountRequest("abuse"));

        assertThat(response.getStatusCode().value()).isEqualTo(202);
        assertThat(response.getBody().code()).isEqualTo("ACCOUNT_SUSPENSION_DEFERRED");
        assertThat(response.getBody().data().deferred()).isTrue();
    }

    @Test
    void clearingReturnsTheNewStatus() {
        when(suspensions.clearSuspension(accountId, admin))
                .thenReturn(new SuspensionResult(AccountStatus.ACTIVE, false, 0));

        var response = controller.clearSuspension(requestFrom(admin), accountId);

        assertThat(response.getBody().data().status()).isEqualTo(AccountStatus.ACTIVE);
        assertThat(response.getBody().data().deferredSuspensionCleared()).isFalse();
    }

    @Test
    void revokingReturnsTheNumberOfSessions() {
        when(sessions.revokeAllSessions(accountId, admin)).thenReturn(3);

        var response = controller.revokeSessions(requestFrom(admin), accountId);

        assertThat(response.getBody().data().revokedSessions()).isEqualTo(3);
    }

    private static AdminCaller caller(Set<AdminScope> scopes) {
        return new AdminCaller("admin", scopes, "alice", "req-1", "203.0.113.7");
    }

    private static MockHttpServletRequest requestFrom(AdminCaller caller) {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setAttribute(AdminKeyVerifier.CALLER_ATTRIBUTE, caller);
        return request;
    }

    private static void assertForbidden(ThrowingCallable call) {
        assertThatThrownBy(call).isInstanceOfSatisfying(ApiException.class,
                exception -> assertThat(exception.getErrorCode()).isEqualTo(ErrorCode.FORBIDDEN));
    }
}
