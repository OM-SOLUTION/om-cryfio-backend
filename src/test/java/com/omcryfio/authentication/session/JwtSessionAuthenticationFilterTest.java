package com.omcryfio.authentication.session;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.omcryfio.account.domain.enums.AccountStatus;
import com.omcryfio.account.repository.AccountSessionRepository;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.BadJwtException;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;

import java.io.IOException;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class JwtSessionAuthenticationFilterTest {

    private final UUID accountId = UUID.randomUUID();
    private final UUID sessionId = UUID.randomUUID();
    private final JwtDecoder decoder = mock(JwtDecoder.class);
    private final AccountSessionRepository sessions = mock(AccountSessionRepository.class);
    private final JwtSessionAuthenticationFilter filter = new JwtSessionAuthenticationFilter(decoder, sessions,new ObjectMapper().findAndRegisterModules());

    private final MockHttpServletResponse response = new MockHttpServletResponse();
    private final AtomicBoolean continued = new AtomicBoolean();
    private final AtomicReference<Authentication> seenByChain = new AtomicReference<>();
    private final FilterChain chain = (request, reply) -> {
        continued.set(true);
        seenByChain.set(SecurityContextHolder.getContext().getAuthentication());
    };

    @AfterEach
    void clearContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void anActiveSessionIsAuthenticatedForThisRequestOnly() throws Exception {
        token(accountId.toString(), sessionId.toString());
        sessionIsActive(true);

        send("Bearer token");

        assertThat(seenByChain.get().getPrincipal()).isEqualTo(new AuthenticatedSession(accountId, sessionId));
        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
    }

    @Test
    void aRevokedOrExpiredSessionIsRejected() throws Exception {
        token(accountId.toString(), sessionId.toString());
        sessionIsActive(false);

        send("Bearer token");

        assertRejected();
    }

    @Test
    void anInvalidTokenIsRejected() throws Exception {
        when(decoder.decode("token")).thenThrow(new BadJwtException("bad"));

        send("Bearer token");

        assertRejected();
    }

    @ParameterizedTest
    @CsvSource(value = {
            "not-a-uuid, 00000000-0000-0000-0000-000000000001",
            "00000000-0000-0000-0000-000000000001, not-a-uuid",
            "00000000-0000-0000-0000-000000000001, NONE"
    }, nullValues = "NONE")
    void aTokenWithUnusableClaimsIsRejected(String subject, String sid) throws Exception {
        token(subject, sid);

        send("Bearer token");

        assertRejected();
        verifyNoInteractions(sessions);
    }

    @Test
    void anEmptyBearerTokenIsRejected() throws Exception {
        send("Bearer   ");

        assertRejected();
        verifyNoInteractions(decoder);
    }

    @ParameterizedTest
    @CsvSource(value = {"NONE", "Basic dXNlcjpwYXNz"}, nullValues = "NONE")
    void requestsWithoutABearerTokenContinueAnonymously(String header) throws Exception {
        send(header);

        assertThat(continued).isTrue();
        assertThat(seenByChain.get()).isNull();
        verifyNoInteractions(decoder);
    }

    @Test
    void theRegistrationUploadKeepsItsOwnBearerToken() throws Exception {
        MockHttpServletRequest request =
                new MockHttpServletRequest("PUT", "/api/v1/registrations/encryption-material");
        request.setServletPath("/api/v1/registrations/encryption-material");
        request.addHeader("Authorization", "Bearer registration-token");

        filter.doFilter(request, response, chain);

        assertThat(continued).isTrue();
        verifyNoInteractions(decoder);
    }

    private void token(String subject, String sid) {
        Jwt jwt = mock(Jwt.class);
        when(jwt.getSubject()).thenReturn(subject);
        when(jwt.getClaimAsString("sid")).thenReturn(sid);
        when(decoder.decode("token")).thenReturn(jwt);
    }

    private void sessionIsActive(boolean active) {
        when(sessions.existsAccountByIdAndAccount_IdAndAccount_StatusAndRevokedAtIsNullAndExpiresAtAfter(
                eq(sessionId), eq(accountId), eq(AccountStatus.ACTIVE), any())).thenReturn(active);
    }

    private void send(String authorization) throws ServletException, IOException {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/account/profile");
        request.setServletPath("/api/v1/account/profile");
        if (authorization != null) request.addHeader("Authorization", authorization);
        filter.doFilter(request, response, chain);
    }

    private void assertRejected() {
        assertThat(response.getStatus()).isEqualTo(401);
        assertThat(continued).isFalse();
    }
}
