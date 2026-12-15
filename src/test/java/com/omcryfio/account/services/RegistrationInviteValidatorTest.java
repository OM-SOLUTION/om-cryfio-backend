package com.omcryfio.account.services;

import com.omcryfio.common.exception.ApiException;
import com.omcryfio.common.exception.ErrorCode;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.InstanceOfAssertFactories.type;

class RegistrationInviteValidatorTest {

    private final RegistrationInviteValidator inviteOnly = new RegistrationInviteValidator(true, " Beta-2030 ");

    @Test
    void openRegistrationNeedsNoCode() {
        assertThatCode(() -> new RegistrationInviteValidator(false, "").validate(null)).doesNotThrowAnyException();
    }

    @Test
    void acceptsTheCodeIgnoringSurroundingSpaces() {
        assertThatCode(() -> inviteOnly.validate("  Beta-2030 ")).doesNotThrowAnyException();
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"   ", "beta-2030", "Beta-203", "Beta-20300"})
    void rejectsAMissingOrWrongCode(String code) {
        assertThatThrownBy(() -> inviteOnly.validate(code))
                .asInstanceOf(type(ApiException.class))
                .extracting(ApiException::getErrorCode)
                .isEqualTo(ErrorCode.INVITE_CODE_INVALID);
    }

    @Test
    void refusesToStartWithAnUnusableConfiguration() {
        assertThatThrownBy(() -> new RegistrationInviteValidator(true, " "))
                .isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> new RegistrationInviteValidator(true, null))
                .isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> new RegistrationInviteValidator(false, "a".repeat(65)))
                .isInstanceOf(IllegalStateException.class);
    }
}
