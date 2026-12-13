package com.omcryfio.account.domain;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AccountProfileTest {

    private final Account account = Account.createPending("user@example.com");

    @Test
    void trimsNamesAndLowercasesTheUsername() {
        AccountProfile profile = AccountProfile.create(account, " Ada ", " Lovelace ", " Ada_1815 ");

        assertThat(profile.getFirstName()).isEqualTo("Ada");
        assertThat(profile.getLastName()).isEqualTo("Lovelace");
        assertThat(profile.getUsername()).isEqualTo("ada_1815");
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = "   ")
    void theUsernameIsOptional(String username) {
        assertThat(AccountProfile.create(account, "Ada", "Lovelace", username).getUsername()).isNull();
    }

    @ParameterizedTest
    @ValueSource(strings = {"ab", "has space", "dash-ed", "abcdefghijklmnopqrstuvwxyz12345"})
    void rejectsAnInvalidUsername(String username) {
        assertThatThrownBy(() -> AccountProfile.create(account, "Ada", "Lovelace", username))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = "   ")
    void requiresBothNames(String name) {
        assertThatThrownBy(() -> AccountProfile.create(account, name, "Lovelace", null))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> AccountProfile.create(account, "Ada", name, null))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void limitsNamesTo100Characters() {
        assertThat(AccountProfile.create(account, "a".repeat(100), "b", null).getFirstName()).hasSize(100);
        assertThatThrownBy(() -> AccountProfile.create(account, "a".repeat(101), "b", null))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
