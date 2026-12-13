package com.omcryfio.account.domain;

import org.junit.jupiter.api.Test;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AccountEmailVerificationTest {

    private static final Instant NOW = Instant.parse("2030-01-01T00:00:00Z");

    private final AccountEmailVerification verification = AccountEmailVerification.create(
            Account.createPending("user@example.com"), "hash", NOW, NOW.plusSeconds(60));

    @Test
    void expiresExactlyAtItsExpiryTime() {
        assertThat(verification.isExpired(NOW.minusMillis(1))).isFalse();
        assertThat(verification.isExpired(NOW)).isTrue();
    }

    @Test
    void stopsCountingAtFiveFailedAttempts() {
        for (int i = 0; i < 4; i++) verification.recordFailedAttempt();
        assertThat(verification.hasTooManyFailedAttempts()).isFalse();

        verification.recordFailedAttempt();
        verification.recordFailedAttempt();

        assertThat(verification.hasTooManyFailedAttempts()).isTrue();
        assertThat(verification.getFailedAttemptCount()).isEqualTo((short) 5);
    }

    @Test
    void replacingTheCodeResetsAttemptsOnlyWhenAsked() {
        verification.recordFailedAttempt();

        verification.replaceCode("second", NOW, NOW, false);
        assertThat(verification.getFailedAttemptCount()).isEqualTo((short) 1);

        verification.replaceCode("third", NOW, NOW, true);
        assertThat(verification.getFailedAttemptCount()).isZero();
        assertThat(verification.getCodeHash()).isEqualTo("third");
    }

    @Test
    void cannotChangeOnceVerified() {
        verification.markVerified(NOW);

        assertThatThrownBy(() -> verification.markVerified(NOW)).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> verification.replaceCode("other", NOW, NOW, true))
                .isInstanceOf(IllegalStateException.class);
    }
}
