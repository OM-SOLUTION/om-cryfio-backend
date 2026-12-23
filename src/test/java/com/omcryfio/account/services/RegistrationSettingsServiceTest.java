package com.omcryfio.account.services;

import com.omcryfio.account.domain.RegistrationSettings;
import com.omcryfio.account.domain.enums.RegistrationMode;
import com.omcryfio.account.repository.RegistrationSettingsRepository;
import com.omcryfio.audit.AuditAction;
import com.omcryfio.audit.AuditService;
import com.omcryfio.common.exception.ApiException;
import com.omcryfio.common.exception.ErrorCode;
import com.omcryfio.security.admin.AdminCaller;
import com.omcryfio.security.admin.AdminScope;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static com.omcryfio.account.services.RegistrationSettingsFixture.settings;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.InstanceOfAssertFactories.type;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class RegistrationSettingsServiceTest {

    private static final String GENERATED_CODE = "[A-HJKMNP-Z2-9]{16}";

    private final RegistrationSettingsRepository repository = mock(RegistrationSettingsRepository.class);
    private final AuditService audit = mock(AuditService.class);
    private final RegistrationSettingsService service = new RegistrationSettingsService(repository, audit);
    private final AdminCaller caller = new AdminCaller(
            "owner", Set.of(AdminScope.REGISTRATION_MANAGE), "alice", "req-1", "203.0.113.7");

    // --- reading

    @Test
    void failsLoudlyWhenTheRowIsMissing() {
        assertThatThrownBy(service::current).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> service.changeMode(RegistrationMode.OPEN, caller))
                .isInstanceOf(IllegalStateException.class);
        verifyNoInteractions(audit);
    }

    // --- mode

    @ParameterizedTest
    @CsvSource({"OPEN,CLOSED", "CLOSED,OPEN", "INVITE_ONLY,OPEN", "OPEN,INVITE_ONLY"})
    void changesTheModeAndAuditsBothValues(RegistrationMode from, RegistrationMode to) {
        stored(from, "Beta-2030");

        RegistrationSettings result = service.changeMode(to, caller);

        assertThat(result.getMode()).isEqualTo(to);
        assertThat(result.getInviteCode()).isEqualTo("Beta-2030");
        verify(audit).record(caller, AuditAction.REGISTRATION_MODE_CHANGED, null,
                Map.of("from", from.name(), "to", to.name(), "inviteCodeGenerated", false));
    }

    @Test
    void doesNotAuditWhenTheModeIsAlreadySet() {
        stored(RegistrationMode.CLOSED, null);

        assertThat(service.changeMode(RegistrationMode.CLOSED, caller).getMode()).isEqualTo(RegistrationMode.CLOSED);

        verifyNoInteractions(audit);
    }

    @Test
    void generatesACodeWhenSwitchingToInviteOnlyWithoutOne() {
        stored(RegistrationMode.OPEN, null);

        RegistrationSettings result = service.changeMode(RegistrationMode.INVITE_ONLY, caller);

        assertThat(result.getInviteCode()).matches(GENERATED_CODE);
        verify(audit).record(caller, AuditAction.REGISTRATION_MODE_CHANGED, null,
                Map.of("from", "OPEN", "to", "INVITE_ONLY", "inviteCodeGenerated", true));
    }

    // --- invite code

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = "   ")
    void generatesACodeWhenNoneIsGiven(String requested) {
        stored(RegistrationMode.INVITE_ONLY, "Beta-2030");

        assertThat(service.changeInviteCode(requested, caller).getInviteCode()).matches(GENERATED_CODE);

        verify(audit).record(caller, AuditAction.REGISTRATION_INVITE_CODE_CHANGED, null, Map.of("generated", true));
    }

    @Test
    void generatesADifferentCodeEachTime() {
        stored(RegistrationMode.INVITE_ONLY, "Beta-2030");

        String first = service.changeInviteCode(null, caller).getInviteCode();
        String second = service.changeInviteCode(null, caller).getInviteCode();

        assertThat(second).isNotEqualTo(first);
    }

    /** The exact audit details also prove that the code itself is never written to the log. */
    @Test
    void savesAChosenCodeTrimmedWithoutAuditingIt() {
        stored(RegistrationMode.INVITE_ONLY, "Beta-2030");

        assertThat(service.changeInviteCode("  New_code-1 ", caller).getInviteCode()).isEqualTo("New_code-1");

        verify(audit).record(caller, AuditAction.REGISTRATION_INVITE_CODE_CHANGED, null, Map.of("generated", false));
    }

    @Test
    void acceptsCodesAtBothLengthLimits() {
        stored(RegistrationMode.INVITE_ONLY, "Beta-2030");

        assertThat(service.changeInviteCode("abcdef", caller).getInviteCode()).isEqualTo("abcdef");
        assertThat(service.changeInviteCode("a".repeat(64), caller).getInviteCode()).hasSize(64);
    }

    @ParameterizedTest
    @ValueSource(strings = {"abcde", "has space", "accentué", "semi;colon",
            "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa"})
    void rejectsAnInvalidCodeAndKeepsTheOldOne(String code) {
        RegistrationSettings stored = stored(RegistrationMode.INVITE_ONLY, "Beta-2030");

        assertThatThrownBy(() -> service.changeInviteCode(code, caller))
                .asInstanceOf(type(ApiException.class))
                .extracting(ApiException::getErrorCode)
                .isEqualTo(ErrorCode.VALIDATION_ERROR);

        assertThat(stored.getInviteCode()).isEqualTo("Beta-2030");
        verifyNoInteractions(audit);
    }

    // --- first start

    @Test
    void copiesTheEnvValuesOnTheFirstStart() {
        service.seedIfMissing(true, " Beta-2030 ");

        verify(repository).insertIfMissing("INVITE_ONLY", "Beta-2030");
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = "  ")
    void startsOpenWithoutACode(String code) {
        service.seedIfMissing(false, code);

        verify(repository).insertIfMissing("OPEN", null);
    }

    @Test
    void ignoresTheEnvValuesOnceTheRowExists() {
        when(repository.existsById(RegistrationSettings.SINGLETON_ID)).thenReturn(true);

        service.seedIfMissing(true, null);

        verify(repository, never()).insertIfMissing(any(), any());
    }

    @Test
    void refusesToStartWithAnUnusableConfiguration() {
        assertThatThrownBy(() -> service.seedIfMissing(true, " ")).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> service.seedIfMissing(true, null)).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> service.seedIfMissing(false, "a".repeat(65)))
                .isInstanceOf(IllegalStateException.class);

        verify(repository, never()).insertIfMissing(any(), any());
    }

    private RegistrationSettings stored(RegistrationMode mode, String inviteCode) {
        RegistrationSettings settings = settings(mode, inviteCode);
        when(repository.findByIdForUpdate(RegistrationSettings.SINGLETON_ID)).thenReturn(Optional.of(settings));
        return settings;
    }
}
