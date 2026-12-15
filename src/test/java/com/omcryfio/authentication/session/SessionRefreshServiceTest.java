package com.omcryfio.authentication.session;

import com.omcryfio.account.domain.Account;
import com.omcryfio.account.domain.AccountSession;
import com.omcryfio.account.domain.UsedRefreshToken;
import com.omcryfio.account.repository.AccountSessionRepository;
import com.omcryfio.account.repository.DeviceRefreshProofRepository;
import com.omcryfio.account.repository.UsedRefreshTokenRepository;
import com.omcryfio.authentication.DeviceProofVerifier;
import com.omcryfio.authentication.DeviceProofs;
import com.omcryfio.authentication.dto.RefreshTokenRequest;
import com.omcryfio.authentication.dto.RefreshTokenResponse;
import com.omcryfio.common.exception.ApiException;
import com.omcryfio.common.exception.ErrorCode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.AdditionalMatchers.aryEq;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class SessionRefreshServiceTest {

    private static final String URI = "https://api.example.test/api/v1/auth/refresh";
    private static final String TOKEN = "current-refresh-token";

    private final AccountSessionRepository sessions = mock(AccountSessionRepository.class);
    private final UsedRefreshTokenRepository usedTokens = mock(UsedRefreshTokenRepository.class);
    private final DeviceRefreshProofRepository proofs = mock(DeviceRefreshProofRepository.class);
    private final JwtEncoder jwtEncoder = mock(JwtEncoder.class);
    private final SessionTokenService tokens = new SessionTokenService(jwtEncoder);
    private final DeviceProofVerifier verifier = new DeviceProofVerifier();
    private final DeviceProofs device = new DeviceProofs();
    private final SessionRefreshService service = new SessionRefreshService(
            sessions, usedTokens, tokens, proofs, new DeviceRefreshProofValidator(URI, verifier));

    private final Account account = activeAccount();

    @BeforeEach
    void setUp() {
        Jwt jwt = mock(Jwt.class);
        when(jwt.getTokenValue()).thenReturn("access-token");
        when(jwtEncoder.encode(any())).thenReturn(jwt);
        when(proofs.recordIfNew(any(), any(), anyString(), any())).thenReturn(1);
    }

    @Test
    void rotatesTheTokenAndRemembersTheOldOne() {
        AccountSession session = session(TOKEN, Instant.now().plusSeconds(3600));
        Instant expiresAt = session.getExpiresAt();
        currentSession(session);

        RefreshTokenResponse response = service.refresh(request(TOKEN));

        assertThat(response.accessToken()).isEqualTo("access-token");
        assertThat(response.refreshToken()).isNotEqualTo(TOKEN);
        assertThat(session.getRefreshTokenHash()).isEqualTo(tokens.hashRefreshToken(response.refreshToken()));
        assertThat(session.getExpiresAt()).isEqualTo(expiresAt);
        ArgumentCaptor<UsedRefreshToken> used = ArgumentCaptor.forClass(UsedRefreshToken.class);
        verify(usedTokens).save(used.capture());
        assertThat(used.getValue().getTokenHash()).isEqualTo(tokens.hashRefreshToken(TOKEN));
        verify(proofs).recordIfNew(any(), eq(session.getId()), anyString(), any());
    }

    @Test
    void allowsARetryInsideTheGracePeriod() {
        AccountSession session = session("newer-token", Instant.now().plusSeconds(3600));
        reusedToken(session, Instant.now().minusSeconds(5));

        RefreshTokenResponse response = service.refresh(request(TOKEN));

        assertThat(session.getRevokedAt()).isNull();
        assertThat(session.getRefreshTokenHash()).isEqualTo(tokens.hashRefreshToken(response.refreshToken()));
        verify(usedTokens, never()).save(any());
    }

    @Test
    void revokesTheSessionWhenAnOldTokenIsReusedLater() {
        AccountSession session = session("newer-token", Instant.now().plusSeconds(3600));
        reusedToken(session, Instant.now().minusSeconds(60));

        assertRejected(request(TOKEN));

        assertThat(session.getRevokedAt()).isNotNull();
        assertThat(session.getRefreshTokenHash()).isEqualTo(tokens.hashRefreshToken("newer-token"));
    }

    @Test
    void rejectsAnUnknownToken() {
        assertRejected(request("never-issued"));
    }

    @Test
    void rejectsARevokedSession() {
        AccountSession session = session(TOKEN, Instant.now().plusSeconds(3600));
        session.revoke(Instant.now());
        currentSession(session);

        assertRejectedWithoutChanges(session, request(TOKEN));
    }

    @Test
    void rejectsAnExpiredSession() {
        AccountSession session = session(TOKEN, Instant.now().minusSeconds(1));
        currentSession(session);

        assertRejectedWithoutChanges(session, request(TOKEN));
    }

    @Test
    void rejectsAnAccountThatIsNotActive() {
        ReflectionTestUtils.setField(account, "status",
                com.omcryfio.account.domain.enums.AccountStatus.PENDING_REGISTRATION);
        AccountSession session = session(TOKEN, Instant.now().plusSeconds(3600));
        currentSession(session);

        assertRejectedWithoutChanges(session, request(TOKEN));
    }

    @Test
    void rejectsAProofFromAnotherDevice() {
        AccountSession session = session(TOKEN, Instant.now().plusSeconds(3600));
        currentSession(session);

        assertRejectedWithoutChanges(session, new RefreshTokenRequest(TOKEN, proof(new DeviceProofs(), TOKEN)));
        verify(proofs, never()).recordIfNew(any(), any(), anyString(), any());
    }

    @Test
    void rejectsAReplayedProof() {
        AccountSession session = session(TOKEN, Instant.now().plusSeconds(3600));
        currentSession(session);
        when(proofs.recordIfNew(any(), any(), anyString(), any())).thenReturn(0);

        assertRejectedWithoutChanges(session, request(TOKEN));
    }

    private void assertRejectedWithoutChanges(AccountSession session, RefreshTokenRequest request) {
        byte[] before = session.getRefreshTokenHash();

        assertRejected(request);

        assertThat(session.getRefreshTokenHash()).isEqualTo(before);
        verify(usedTokens, never()).save(any());
    }

    private void assertRejected(RefreshTokenRequest request) {
        assertThatThrownBy(() -> service.refresh(request))
                .isInstanceOfSatisfying(ApiException.class,
                        exception -> assertThat(exception.getErrorCode()).isEqualTo(ErrorCode.UNAUTHORIZED));
        verify(jwtEncoder, never()).encode(any());
    }

    private void currentSession(AccountSession session) {
        when(sessions.findByRefreshTokenHashForUpdate(aryEq(session.getRefreshTokenHash())))
                .thenReturn(Optional.of(session));
    }

    private void reusedToken(AccountSession session, Instant usedAt) {
        byte[] hash = tokens.hashRefreshToken(TOKEN);
        when(usedTokens.findByTokenHash(aryEq(hash)))
                .thenReturn(Optional.of(UsedRefreshToken.create(hash, session, usedAt)));
        when(sessions.findByIdForUpdate(session.getId())).thenReturn(Optional.of(session));
    }

    private AccountSession session(String token, Instant expiresAt) {
        return AccountSession.create(account, tokens.hashRefreshToken(token), "phone", expiresAt, device.publicJwk());
    }

    private RefreshTokenRequest request(String token) {
        return new RefreshTokenRequest(token, proof(device, token));
    }

    private String proof(DeviceProofs signer, String token) {
        return signer.sign(DeviceProofs.REFRESH_TYPE, DeviceProofs.claims()
                .claim("htm", "POST")
                .claim("htu", URI)
                .claim("refresh_token_hash", verifier.sha256(token)));
    }

    private static Account activeAccount() {
        Account account = Account.createPending("user@example.com");
        account.markEmailVerified(Instant.now());
        account.activate(Instant.now());
        ReflectionTestUtils.setField(account, "id", UUID.randomUUID());
        return account;
    }
}
