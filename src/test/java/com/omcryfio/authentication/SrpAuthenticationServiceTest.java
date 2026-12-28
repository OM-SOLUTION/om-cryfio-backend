package com.omcryfio.authentication;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.omcryfio.account.domain.Account;
import com.omcryfio.account.domain.AccountSession;
import com.omcryfio.account.domain.AccountSrpCredential;
import com.omcryfio.account.repository.AccountRepository;
import com.omcryfio.account.repository.AccountSessionRepository;
import com.omcryfio.account.repository.AccountSrpCredentialRepository;
import com.omcryfio.account.domain.enums.AccountStatus;
import com.omcryfio.audit.AuditAction;
import com.omcryfio.audit.AuditService;
import com.omcryfio.authentication.dto.SrpLoginFinishRequest;
import com.omcryfio.authentication.dto.SrpLoginFinishResponse;
import com.omcryfio.authentication.dto.SrpLoginStartRequest;
import com.omcryfio.authentication.dto.SrpLoginStartResponse;
import com.omcryfio.authentication.session.DevicePublicKeyValidator;
import com.omcryfio.authentication.session.SessionTokenService;
import com.omcryfio.authentication.srp.FakeSaltService;
import com.omcryfio.authentication.srp.InMemoryRedis;
import com.omcryfio.authentication.srp.SrpConfiguration;
import com.omcryfio.authentication.srp.SrpLoginChallengeService;
import com.omcryfio.common.exception.ApiException;
import com.omcryfio.common.exception.ErrorCode;
import com.omcryfio.config.AuthenticationProperties;
import com.omcryfio.security.LoginAttemptLimiter;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.bouncycastle.crypto.CryptoException;
import org.bouncycastle.crypto.agreement.srp.SRP6Client;
import org.bouncycastle.crypto.agreement.srp.SRP6VerifierGenerator;
import org.bouncycastle.util.BigIntegers;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Base64;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** Runs a real SRP client against the service; only storage is mocked. */
class SrpAuthenticationServiceTest {

    private static final String EMAIL = "user@example.com";
    // The client side would derive this from the password with Argon2id; any bytes work here.
    private static final byte[] PASSWORD = "derived-password-key".getBytes(StandardCharsets.UTF_8);
    private static final byte[] SALT = "0123456789abcdef".getBytes(StandardCharsets.UTF_8);

    private final AccountRepository accounts = mock(AccountRepository.class);
    private final AccountSrpCredentialRepository credentials = mock(AccountSrpCredentialRepository.class);
    private final AccountSessionRepository sessions = mock(AccountSessionRepository.class);
    private final LoginAttemptLimiter limiter = mock(LoginAttemptLimiter.class);
    private final AuditService audit = mock(AuditService.class);
    private final JwtEncoder jwtEncoder = mock(JwtEncoder.class);
    private final InMemoryRedis redis = new InMemoryRedis();
    private final DeviceProofVerifier proofVerifier = new DeviceProofVerifier();
    private final DeviceProofs device = new DeviceProofs();

    private SrpAuthenticationService service;
    private Account account;

    @BeforeEach
    void setUp() {
        AuthenticationProperties properties = new AuthenticationProperties();
        properties.setFakeSaltSecret("fake-salt-secret");
        service = new SrpAuthenticationService(
                accounts,
                credentials,
                new FakeSaltService(properties),
                new SrpLoginChallengeService(redis.template, new ObjectMapper()),
                sessions,
                new SessionTokenService(jwtEncoder),
                new DevicePublicKeyValidator(),
                new DeviceLoginProofValidator(proofVerifier),
                limiter,
                audit);

        account = Account.createPending(EMAIL);
        account.markEmailVerified(Instant.now());
        account.activate(Instant.now());
        ReflectionTestUtils.setField(account, "id", UUID.randomUUID());
        when(accounts.findByEmail(EMAIL)).thenReturn(Optional.of(account));
        when(accounts.findByIdForUpdate(account.getId())).thenReturn(Optional.of(account));
        when(credentials.findById(account.getId())).thenReturn(Optional.of(credential()));

        Jwt jwt = mock(Jwt.class);
        when(jwt.getTokenValue()).thenReturn("access-token");
        when(jwtEncoder.encode(any())).thenReturn(jwt);
    }

    @Test
    void correctPasswordCreatesADeviceBoundSession() throws CryptoException {
        Attempt attempt = attempt(EMAIL, PASSWORD);

        SrpLoginFinishResponse response = service.finish(finishRequest(attempt, device));

        assertThat(attempt.client().verifyServerEvidenceMessage(
                new BigInteger(1, Base64.getUrlDecoder().decode(response.serverProof())))).isTrue();
        assertThat(response.accessToken()).isEqualTo("access-token");
        ArgumentCaptor<AccountSession> session = ArgumentCaptor.forClass(AccountSession.class);
        verify(sessions).save(session.capture());
        assertThat(session.getValue().getAccount()).isSameAs(account);
        assertThat(session.getValue().getDevicePublicJwk()).contains("P-256").doesNotContain("\"d\"");
        assertThat(session.getValue().getRefreshTokenHash())
                .isEqualTo(new SessionTokenService(jwtEncoder).hashRefreshToken(response.refreshToken()));
        verify(limiter).reset(EMAIL);
        verify(limiter, never()).recordFailure(any());
    }

    @Test
    void emailIsNormalizedAndStoredKdfSettingsAreReturned() throws CryptoException {
        SrpLoginStartResponse start = attempt("  User@Example.COM ", PASSWORD).start();

        assertThat(start.passwordKdfSalt()).isEqualTo(encode(SALT));
        assertThat(start.passwordKdfMemoryKiB()).isEqualTo(65536);
        assertThat(start.passwordKdfIterations()).isEqualTo(3);
        assertThat(start.passwordKdfParallelism()).isEqualTo(4);
        assertThat(start.passwordKdfOutputBytes()).isEqualTo(32);
    }

    @Test
    void wrongPasswordIsRejectedAndCounted() throws CryptoException {
        Attempt attempt = attempt(EMAIL, "wrong".getBytes(StandardCharsets.UTF_8));

        assertError(() -> service.finish(finishRequest(attempt, device)), ErrorCode.UNAUTHORIZED);

        verify(sessions, never()).save(any());
        verify(limiter).recordFailure(EMAIL);
        verify(limiter, never()).reset(any());
    }

    @Test
    void unknownEmailGetsAStableNormalLookingReplyButCannotLogIn() throws CryptoException {
        Attempt first = attempt("nobody@example.com", PASSWORD);
        Attempt second = attempt("nobody@example.com", PASSWORD);

        assertThat(first.start().passwordKdfSalt()).isEqualTo(second.start().passwordKdfSalt());
        assertThat(Base64.getUrlDecoder().decode(first.start().passwordKdfSalt())).hasSize(16);
        assertThat(Base64.getUrlDecoder().decode(first.start().serverPublicValue())).hasSize(384);
        assertThat(first.start().passwordKdfMemoryKiB()).isEqualTo(65536);
        assertError(() -> service.finish(finishRequest(first, device)), ErrorCode.UNAUTHORIZED);
        verify(limiter).recordFailure("nobody@example.com");
        verify(sessions, never()).save(any());
    }

    @Test
    void aChallengeCannotBeUsedTwice() throws CryptoException {
        SrpLoginFinishRequest request = finishRequest(attempt(EMAIL, PASSWORD), device);
        service.finish(request);

        assertError(() -> service.finish(request), ErrorCode.UNAUTHORIZED);
    }

    @Test
    void aBlockedEmailCannotStart() {
        when(limiter.isBlocked(EMAIL)).thenReturn(true);

        assertError(() -> service.start(new SrpLoginStartRequest(EMAIL, "ignored")),
                ErrorCode.LOGIN_ATTEMPTS_EXCEEDED);
        assertThat(redis.values).isEmpty();
    }

    @Test
    void anEmailBlockedAfterStartingCannotFinish() throws CryptoException {
        Attempt attempt = attempt(EMAIL, PASSWORD);
        when(limiter.isBlocked(EMAIL)).thenReturn(true);

        assertError(() -> service.finish(finishRequest(attempt, device)), ErrorCode.LOGIN_ATTEMPTS_EXCEEDED);
        verify(sessions, never()).save(any());
    }

    @Test
    void aProofSignedByAnotherDeviceCreatesNoSession() throws CryptoException {
        Attempt attempt = attempt(EMAIL, PASSWORD);
        SrpLoginFinishRequest valid = finishRequest(attempt, device);
        SrpLoginFinishRequest mismatched = new SrpLoginFinishRequest(valid.challengeId(), valid.clientProof(),
                valid.deviceName(), new DeviceProofs().publicJwk(), valid.deviceLoginProof());

        assertError(() -> service.finish(mismatched), ErrorCode.UNAUTHORIZED);
        verify(sessions, never()).save(any());
        verify(limiter).recordFailure(EMAIL);
    }

    @Test
    void aSuspendedAccountIsToldSoOnlyAfterProvingThePassword() throws CryptoException {
        account.requestSuspension();
        Attempt correct = attempt(EMAIL, PASSWORD);
        Attempt wrong = attempt(EMAIL, "wrong".getBytes(StandardCharsets.UTF_8));

        assertError(() -> service.finish(finishRequest(wrong, device)), ErrorCode.UNAUTHORIZED);
        verify(limiter).recordFailure(EMAIL);
        assertError(() -> service.finish(finishRequest(correct, device)), ErrorCode.ACCOUNT_SUSPENDED);

        verify(limiter).recordFailure(EMAIL);
        verify(sessions, never()).save(any());
        verifyNoInteractions(audit);
    }

    @Test
    void loggingInCancelsAPendingDeletion() throws CryptoException {
        account.requestDeletion(Instant.now());

        service.finish(finishRequest(attempt(EMAIL, PASSWORD), device));

        assertThat(account.getStatus()).isEqualTo(AccountStatus.ACTIVE);
        verify(sessions).save(any());
        verifyNoInteractions(audit);
    }

    @Test
    void aDeferredSuspensionIsAppliedAtLoginInsteadOfCreatingASession() throws CryptoException {
        account.requestDeletion(Instant.now());
        account.requestSuspension();

        assertError(() -> service.finish(finishRequest(attempt(EMAIL, PASSWORD), device)),
                ErrorCode.ACCOUNT_SUSPENDED);

        assertThat(account.getStatus()).isEqualTo(AccountStatus.SUSPENDED);
        verify(audit).recordSystem(AuditAction.ACCOUNT_DEFERRED_SUSPENSION_APPLIED, account.getId(), Map.of());
        verify(sessions, never()).save(any());
    }

    @Test
    void aWrongPasswordDoesNotApplyADeferredSuspension() throws CryptoException {
        account.requestDeletion(Instant.now());
        account.requestSuspension();
        Attempt wrong = attempt(EMAIL, "wrong".getBytes(StandardCharsets.UTF_8));

        assertError(() -> service.finish(finishRequest(wrong, device)), ErrorCode.UNAUTHORIZED);

        assertThat(account.getStatus()).isEqualTo(AccountStatus.DELETION_PENDING);
        verifyNoInteractions(audit);
    }

    @Test
    void rejectsAnInvalidClientPublicValue() {
        String zero = encode(new byte[384]);
        String modulus = encode(BigIntegers.asUnsignedByteArray(384, SrpConfiguration.GROUP.getN()));

        for (String value : new String[]{zero, modulus, encode(new byte[383]), "not base64!"}) {
            assertError(() -> service.start(new SrpLoginStartRequest(EMAIL, value)), ErrorCode.INVALID_REQUEST);
        }
        assertThat(redis.values).isEmpty();
    }

    private Attempt attempt(String email, byte[] password) throws CryptoException {
        byte[] identity = EMAIL.getBytes(StandardCharsets.UTF_8);
        SRP6Client client = new SRP6Client();
        client.init(SrpConfiguration.GROUP, SrpConfiguration.newDigest(), new SecureRandom());
        BigInteger clientPublicValue = client.generateClientCredentials(SALT, identity, password);

        SrpLoginStartResponse start = service.start(new SrpLoginStartRequest(
                email, encode(BigIntegers.asUnsignedByteArray(384, clientPublicValue))));

        client.calculateSecret(new BigInteger(1, Base64.getUrlDecoder().decode(start.serverPublicValue())));
        String clientProof = encode(BigIntegers.asUnsignedByteArray(32, client.calculateClientEvidenceMessage()));
        return new Attempt(client, start, clientProof);
    }

    private SrpLoginFinishRequest finishRequest(Attempt attempt, DeviceProofs signer) {
        String challengeId = attempt.start().challengeId();
        String proof = signer.sign(DeviceProofs.LOGIN_TYPE, DeviceProofs.claims()
                .claim("challenge_id", challengeId)
                .claim("srp_proof_hash", proofVerifier.sha256(attempt.clientProof())));
        return new SrpLoginFinishRequest(challengeId, attempt.clientProof(), "phone", signer.publicJwk(), proof);
    }

    private AccountSrpCredential credential() {
        SRP6VerifierGenerator generator = new SRP6VerifierGenerator();
        generator.init(SrpConfiguration.GROUP, SrpConfiguration.newDigest());
        BigInteger verifier = generator.generateVerifier(SALT, EMAIL.getBytes(StandardCharsets.UTF_8), PASSWORD);
        return AccountSrpCredential.create(account, SrpConfiguration.PROTOCOL, SrpConfiguration.GROUP_ID,
                SrpConfiguration.HASH_ALGORITHM, BigIntegers.asUnsignedByteArray(384, verifier),
                "Argon2id", SALT, 65536, 3, 4, 32);
    }

    private static String encode(byte[] value) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(value);
    }

    private static void assertError(ThrowingCallable call, ErrorCode expected) {
        assertThatThrownBy(call).isInstanceOfSatisfying(ApiException.class,
                exception -> assertThat(exception.getErrorCode()).isEqualTo(expected));
    }

    private record Attempt(SRP6Client client, SrpLoginStartResponse start, String clientProof) {}
}
