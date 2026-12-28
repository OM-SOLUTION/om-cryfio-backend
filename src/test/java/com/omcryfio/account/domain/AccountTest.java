package com.omcryfio.account.domain;

import com.omcryfio.account.domain.enums.AccountStatus;
import org.junit.jupiter.api.Test;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AccountTest {

    private static final Instant NOW = Instant.parse("2030-01-01T00:00:00Z");

    @Test
    void newAccountIsPendingWithNormalizedEmailAndDefaultQuota() {
        Account account = Account.createPending("  User@Example.COM ");

        assertThat(account.getEmail()).isEqualTo("user@example.com");
        assertThat(account.getStatus()).isEqualTo(AccountStatus.PENDING_REGISTRATION);
        assertThat(account.getQuotaBytes()).isEqualTo(Account.DEFAULT_QUOTA_BYTES);
    }

    @Test
    void rejectsMissingBlankOrOversizedEmail() {
        assertThatThrownBy(() -> Account.createPending(null)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> Account.createPending("  ")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> Account.createPending("a".repeat(321))).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void cannotActivateBeforeEmailIsVerified() {
        Account account = Account.createPending("user@example.com");

        assertThatThrownBy(() -> account.activate(NOW)).isInstanceOf(IllegalArgumentException.class);
        assertThat(account.getStatus()).isEqualTo(AccountStatus.PENDING_REGISTRATION);
    }

    @Test
    void verifiedAccountCanBeActivatedOnlyOnce() {
        Account account = verifiedAccount();

        account.activate(NOW);

        assertThat(account.getStatus()).isEqualTo(AccountStatus.ACTIVE);
        assertThat(account.getActivatedAt()).isEqualTo(NOW);
        assertThatThrownBy(() -> account.activate(NOW)).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void emailCannotBeVerifiedTwice() {
        Account account = verifiedAccount();

        assertThatThrownBy(() -> account.markEmailVerified(NOW)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void verifiedPendingRegistrationExpiresExactlyAtTheEndOfItsWindow() {
        Account account = verifiedAccount();
        Instant deadline = NOW.plus(Account.REGISTRATION_PHASE_TTL);

        assertThat(account.isPendingRegistrationExpired(deadline.minusMillis(1))).isFalse();
        assertThat(account.isPendingRegistrationExpired(deadline)).isTrue();
    }

    @Test
    void activeAccountNeverExpires() {
        Account account = verifiedAccount();
        account.activate(NOW);

        assertThat(account.isPendingRegistrationExpired(NOW.plus(Account.REGISTRATION_PHASE_TTL))).isFalse();
    }

    @Test
    void suspendingAnActiveAccountIsImmediateAndReversible() {
        Account account = activeAccount();

        assertThat(account.requestSuspension()).isFalse();
        assertThat(account.getStatus()).isEqualTo(AccountStatus.SUSPENDED);
        assertThat(account.isLoginAllowed(NOW)).isFalse();
        assertThatThrownBy(account::requestSuspension).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> account.requestDeletion(NOW)).isInstanceOf(IllegalStateException.class);

        assertThat(account.clearSuspension()).isFalse();
        assertThat(account.getStatus()).isEqualTo(AccountStatus.ACTIVE);
        assertThatThrownBy(account::clearSuspension).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void suspendingDuringDeletionWaitsUntilTheDeletionIsCancelled() {
        Account account = activeAccount();
        account.requestDeletion(NOW);

        assertThat(account.requestSuspension()).isTrue();
        assertThat(account.getStatus()).isEqualTo(AccountStatus.DELETION_PENDING);
        assertThatThrownBy(account::requestSuspension).isInstanceOf(IllegalStateException.class);

        account.cancelDeletion();

        assertThat(account.getStatus()).isEqualTo(AccountStatus.SUSPENDED);
        assertThat(account.isSuspendOnReactivation()).isFalse();
        assertThat(account.getPurgeScheduledAt()).isNull();
    }

    @Test
    void aClearedDeferredSuspensionLetsTheAccountReactivate() {
        Account account = activeAccount();
        account.requestDeletion(NOW);
        account.requestSuspension();

        assertThat(account.clearSuspension()).isTrue();
        assertThat(account.getStatus()).isEqualTo(AccountStatus.DELETION_PENDING);
        assertThatThrownBy(account::clearSuspension).isInstanceOf(IllegalStateException.class);
        account.cancelDeletion();

        assertThat(account.getStatus()).isEqualTo(AccountStatus.ACTIVE);
    }

    @Test
    void aPendingRegistrationCannotBeSuspended() {
        assertThatThrownBy(() -> verifiedAccount().requestSuspension()).isInstanceOf(IllegalStateException.class);
    }

    private static Account activeAccount() {
        Account account = verifiedAccount();
        account.activate(NOW);
        return account;
    }

    private static Account verifiedAccount() {
        Account account = Account.createPending("user@example.com");
        account.markEmailVerified(NOW);
        return account;
    }
}
