package com.omcryfio.account.services;

import com.omcryfio.account.domain.enums.RegistrationMode;
import com.omcryfio.common.exception.ApiException;
import com.omcryfio.common.exception.ErrorCode;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import static com.omcryfio.account.services.RegistrationSettingsFixture.settings;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.InstanceOfAssertFactories.type;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class RegistrationInviteValidatorTest {

    private final RegistrationSettingsService settingsService = mock(RegistrationSettingsService.class);
    private final RegistrationInviteValidator validator = new RegistrationInviteValidator(settingsService);

    @Test
    void openRegistrationNeedsNoCode() {
        current(RegistrationMode.OPEN, null);

        assertThatCode(() -> validator.validate(null)).doesNotThrowAnyException();
    }

    @Test
    void openRegistrationIgnoresAWrongCode() {
        current(RegistrationMode.OPEN, "Beta-2030");

        assertThatCode(() -> validator.validate("wrong")).doesNotThrowAnyException();
    }

    @Test
    void acceptsTheCodeIgnoringSurroundingSpaces() {
        current(RegistrationMode.INVITE_ONLY, "Beta-2030");

        assertThatCode(() -> validator.validate("  Beta-2030 ")).doesNotThrowAnyException();
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"   ", "beta-2030", "Beta-203", "Beta-20300"})
    void rejectsAMissingOrWrongCode(String code) {
        current(RegistrationMode.INVITE_ONLY, "Beta-2030");

        assertRefused(code, ErrorCode.INVITE_CODE_INVALID);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"wrong", "Beta-2030"})
    void closedRegistrationRefusesEveryone(String code) {
        current(RegistrationMode.CLOSED, "Beta-2030");

        assertRefused(code, ErrorCode.REGISTRATION_CLOSED);
    }

    @Test
    void appliesAChangeOnTheNextRegistration() {
        current(RegistrationMode.INVITE_ONLY, "Beta-2030");
        assertThatCode(() -> validator.validate("Beta-2030")).doesNotThrowAnyException();

        current(RegistrationMode.INVITE_ONLY, "Beta-2031");
        assertRefused("Beta-2030", ErrorCode.INVITE_CODE_INVALID);
        assertThatCode(() -> validator.validate("Beta-2031")).doesNotThrowAnyException();
    }

    private void current(RegistrationMode mode, String inviteCode) {
        when(settingsService.current()).thenReturn(settings(mode, inviteCode));
    }

    private void assertRefused(String code, ErrorCode expected) {
        assertThatThrownBy(() -> validator.validate(code))
                .asInstanceOf(type(ApiException.class))
                .extracting(ApiException::getErrorCode)
                .isEqualTo(expected);
    }
}
