package com.omcryfio.admin;

import com.omcryfio.account.domain.enums.RegistrationMode;
import com.omcryfio.account.services.RegistrationSettingsService;
import com.omcryfio.admin.AdminRegistrationController.ChangeInviteCodeRequest;
import com.omcryfio.admin.AdminRegistrationController.ChangeModeRequest;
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

import static com.omcryfio.account.services.RegistrationSettingsFixture.settings;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.InstanceOfAssertFactories.type;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class AdminRegistrationControllerTest {

    private final RegistrationSettingsService service = mock(RegistrationSettingsService.class);
    private final AdminRegistrationController controller =
            new AdminRegistrationController(AdminKeys.verifier(), service);
    private final AdminCaller owner = caller(Set.of(AdminScope.REGISTRATION_MANAGE));

    @Test
    void everyEndpointNeedsTheRegistrationScope() {
        MockHttpServletRequest request =
                requestFrom(caller(EnumSet.complementOf(EnumSet.of(AdminScope.REGISTRATION_MANAGE))));

        assertForbidden(() -> controller.get(request));
        assertForbidden(() -> controller.changeMode(request, new ChangeModeRequest(RegistrationMode.OPEN)));
        assertForbidden(() -> controller.changeInviteCode(request, null));
        verifyNoInteractions(service);
    }

    @Test
    void returnsTheSettingsWithoutCaching() {
        when(service.current()).thenReturn(settings(RegistrationMode.INVITE_ONLY, "Beta-2030"));

        var response = controller.get(requestFrom(owner));

        assertThat(response.getHeaders().getCacheControl()).isEqualTo("no-store");
        assertThat(response.getBody().data().mode()).isEqualTo(RegistrationMode.INVITE_ONLY);
        assertThat(response.getBody().data().inviteCode()).isEqualTo("Beta-2030");
    }

    @Test
    void passesTheCallerAndTheModeOn() {
        when(service.changeMode(RegistrationMode.CLOSED, owner)).thenReturn(settings(RegistrationMode.CLOSED, null));

        var response = controller.changeMode(requestFrom(owner), new ChangeModeRequest(RegistrationMode.CLOSED));

        assertThat(response.getBody().data().mode()).isEqualTo(RegistrationMode.CLOSED);
    }

    @Test
    void aMissingBodyAsksForAGeneratedCode() {
        when(service.changeInviteCode(null, owner)).thenReturn(settings(RegistrationMode.OPEN, "GENERATED"));

        controller.changeInviteCode(requestFrom(owner), null);

        verify(service).changeInviteCode(null, owner);
    }

    @Test
    void passesTheChosenCodeOn() {
        when(service.changeInviteCode("New_code-1", owner)).thenReturn(settings(RegistrationMode.OPEN, "New_code-1"));

        var response = controller.changeInviteCode(requestFrom(owner), new ChangeInviteCodeRequest("New_code-1"));

        assertThat(response.getBody().data().inviteCode()).isEqualTo("New_code-1");
    }

    private static AdminCaller caller(Set<AdminScope> scopes) {
        return new AdminCaller("owner", scopes, "alice", "req-1", "203.0.113.7");
    }

    private static MockHttpServletRequest requestFrom(AdminCaller caller) {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setAttribute(AdminKeyVerifier.CALLER_ATTRIBUTE, caller);
        return request;
    }

    private static void assertForbidden(ThrowingCallable call) {
        assertThatThrownBy(call)
                .asInstanceOf(type(ApiException.class))
                .extracting(ApiException::getErrorCode)
                .isEqualTo(ErrorCode.FORBIDDEN);
    }
}
