package com.omcryfio.account.services;

import com.omcryfio.account.domain.Account;
import com.omcryfio.account.domain.AccountEmailVerification;
import com.omcryfio.account.domain.AccountEncryptionMaterial;
import com.omcryfio.account.domain.AccountProfile;
import com.omcryfio.account.domain.AccountSrpCredential;
import com.omcryfio.account.domain.enums.AccountStatus;
import com.omcryfio.account.domain.enums.RegistrationMode;
import com.omcryfio.account.dto.CompleteRegistrationResponse;
import com.omcryfio.account.dto.PrepareRegistrationRequest;
import com.omcryfio.account.dto.UploadEncryptionMaterialRequest;
import com.omcryfio.account.dto.VerifyEmailRequest;
import com.omcryfio.account.dto.VerifyEmailResponse;
import com.omcryfio.account.repository.AccountEmailVerificationRepository;
import com.omcryfio.account.repository.AccountEncryptionMaterialRepository;
import com.omcryfio.account.repository.AccountProfileRepository;
import com.omcryfio.account.repository.AccountRepository;
import com.omcryfio.account.repository.AccountSrpCredentialRepository;
import com.omcryfio.common.exception.ApiException;
import com.omcryfio.common.exception.ErrorCode;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.Optional;
import java.util.UUID;

import static com.omcryfio.account.services.RegistrationSettingsFixture.settings;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class RegistrationServiceTest {

    private static final String EMAIL = "user@example.com";

    private final AccountRepository accounts = mock(AccountRepository.class);
    private final AccountProfileRepository profiles = mock(AccountProfileRepository.class);
    private final AccountEmailVerificationRepository verifications = mock(AccountEmailVerificationRepository.class);
    private final PasswordEncoder encoder = new BCryptPasswordEncoder(4);
    private final VerificationCodeGenerator generator = mock(VerificationCodeGenerator.class);
    private final VerificationCodeSender sender = mock(VerificationCodeSender.class);
    private final RegistrationTokenService tokens = mock(RegistrationTokenService.class);
    private final AccountEncryptionMaterialRepository materials = mock(AccountEncryptionMaterialRepository.class);
    private final AccountSrpCredentialRepository credentials = mock(AccountSrpCredentialRepository.class);
    private final RegistrationSettingsService registrationSettings = mock(RegistrationSettingsService.class);
    private final RegistrationService service = new RegistrationService(accounts, profiles, verifications, encoder,
            generator, sender, tokens, materials, credentials,
            new RegistrationInviteValidator(registrationSettings));

    private final UUID accountId = UUID.randomUUID();

    @BeforeEach
    void startTransactionSynchronization() {
        TransactionSynchronizationManager.initSynchronization();
        when(generator.generate()).thenReturn("123456");
        when(registrationSettings.current()).thenReturn(settings(RegistrationMode.INVITE_ONLY, "invite"));
    }

    @AfterEach
    void clearTransactionSynchronization() {
        TransactionSynchronizationManager.clearSynchronization();
    }

    // --- signup

    @Test
    void signupSavesAHashedCodeAndSendsItOnlyAfterCommit() {
        service.prepare(signup("Ada_1", "invite"));

        ArgumentCaptor<AccountEmailVerification> saved = ArgumentCaptor.forClass(AccountEmailVerification.class);
        verify(verifications).save(saved.capture());
        verify(accounts).save(any(Account.class));
        verify(profiles).save(any(AccountProfile.class));
        assertThat(saved.getValue().getCodeHash()).isNotEqualTo("123456");
        assertThat(encoder.matches("123456", saved.getValue().getCodeHash())).isTrue();
        verifyNoInteractions(sender);

        commit();

        verify(sender).sendRegistrationCode(EMAIL, "123456", saved.getValue().getExpiresAt());
    }

    @Test
    void anExpiredPendingRegistrationForTheSameEmailIsRemovedFirst() {
        service.prepare(signup(null, "invite"));

        verify(accounts).deleteExpiredPendingAccountByEmail(eq(EMAIL), any(Instant.class));
    }

    @Test
    void aRegisteredEmailIsRefused() {
        when(accounts.existsByEmail(EMAIL)).thenReturn(true);

        assertError(() -> service.prepare(signup(null, "invite")), ErrorCode.EMAIL_ALREADY_REGISTERED);
        assertNothingSaved();
    }

    @Test
    void aTakenUsernameIsRefused() {
        when(profiles.existsByUsername("ada_1")).thenReturn(true);

        assertError(() -> service.prepare(signup("Ada_1", "invite")), ErrorCode.USERNAME_ALREADY_TAKEN);
        assertNothingSaved();
    }

    @Test
    void aBadInviteCodeTouchesNothing() {
        assertError(() -> service.prepare(signup(null, "wrong")), ErrorCode.INVITE_CODE_INVALID);
        verifyNoInteractions(accounts, profiles, verifications, sender);
    }

    @Test
    void closedRegistrationTouchesNothing() {
        when(registrationSettings.current()).thenReturn(settings(RegistrationMode.CLOSED, "invite"));

        assertError(() -> service.prepare(signup(null, "invite")), ErrorCode.REGISTRATION_CLOSED);
        verifyNoInteractions(accounts, profiles, verifications, sender);
    }

    // --- email verification

    @Test
    void theCorrectCodeVerifiesTheEmailAndReturnsAToken() {
        Account account = pendingAccount();
        AccountEmailVerification verification = verification(account, Instant.now().plusSeconds(600));
        when(tokens.issue(accountId)).thenReturn("registration-token");

        VerifyEmailResponse response = service.verifyEmail(accountId, new VerifyEmailRequest("123456"));

        assertThat(response.registrationToken()).isEqualTo("registration-token");
        assertThat(account.getEmailVerifiedAt()).isNotNull();
        assertThat(verification.getVerifiedAt()).isNotNull();
    }

    @Test
    void aWrongCodeCountsAnAttempt() {
        Account account = pendingAccount();
        AccountEmailVerification verification = verification(account, Instant.now().plusSeconds(600));

        assertError(() -> service.verifyEmail(accountId, new VerifyEmailRequest("000000")),
                ErrorCode.VERIFICATION_CODE_INVALID);

        assertThat(verification.getFailedAttemptCount()).isEqualTo((short) 1);
        assertThat(account.getEmailVerifiedAt()).isNull();
        verifyNoInteractions(tokens);
    }

    @Test
    void anExpiredCodeIsRefusedEvenIfCorrect() {
        verification(pendingAccount(), Instant.now().minusSeconds(1));

        assertError(() -> service.verifyEmail(accountId, new VerifyEmailRequest("123456")),
                ErrorCode.VERIFICATION_CODE_EXPIRED);
        verifyNoInteractions(tokens);
    }

    @Test
    void afterFiveWrongCodesTheCorrectOneIsRefused() {
        AccountEmailVerification verification = verification(pendingAccount(), Instant.now().plusSeconds(600));
        for (int i = 0; i < 5; i++) verification.recordFailedAttempt();

        assertError(() -> service.verifyEmail(accountId, new VerifyEmailRequest("123456")),
                ErrorCode.VERIFICATION_ATTEMPTS_EXCEEDED);
        verifyNoInteractions(tokens);
    }

    @Test
    void anEmailCannotBeVerifiedTwice() {
        verification(pendingAccount(), Instant.now().plusSeconds(600)).markVerified(Instant.now());

        assertError(() -> service.verifyEmail(accountId, new VerifyEmailRequest("123456")), ErrorCode.CONFLICT);
    }

    @Test
    void unknownActiveAndExpiredAccountsAreRefused() {
        assertError(() -> service.resendEmailVerification(accountId), ErrorCode.RESOURCE_NOT_FOUND);

        Account account = pendingAccount();
        ReflectionTestUtils.setField(account, "status", AccountStatus.ACTIVE);
        assertError(() -> service.resendEmailVerification(accountId), ErrorCode.CONFLICT);

        ReflectionTestUtils.setField(account, "status", AccountStatus.PENDING_REGISTRATION);
        ReflectionTestUtils.setField(account, "createdAt", Instant.now().minus(Duration.ofMinutes(31)));
        assertError(() -> service.resendEmailVerification(accountId), ErrorCode.REGISTRATION_EXPIRED);
    }

    // --- resend

    @Test
    void resendWaitsOneMinute() {
        AccountEmailVerification verification = verification(pendingAccount(), Instant.now().plusSeconds(600));
        ReflectionTestUtils.setField(verification, "resendAvailableAt", Instant.now().plusSeconds(30));

        assertError(() -> service.resendEmailVerification(accountId), ErrorCode.VERIFICATION_RESEND_TOO_SOON);
    }

    @Test
    void resendReplacesTheCodeButKeepsTheAttemptCount() {
        AccountEmailVerification verification = verification(pendingAccount(), Instant.now().plusSeconds(600));
        verification.recordFailedAttempt();
        when(generator.generate()).thenReturn("654321");

        service.resendEmailVerification(accountId);

        assertThat(encoder.matches("654321", verification.getCodeHash())).isTrue();
        assertThat(verification.getFailedAttemptCount()).isEqualTo((short) 1);
        assertThat(verification.getResendAvailableAt()).isAfter(Instant.now().plusSeconds(50));
        verifyNoInteractions(sender);
        commit();
        verify(sender).sendRegistrationCode(EMAIL, "654321", verification.getExpiresAt());
    }

    @Test
    void anExpiredCodeGetsAFreshSetOfAttempts() {
        AccountEmailVerification verification = verification(pendingAccount(), Instant.now().minusSeconds(1));
        for (int i = 0; i < 5; i++) verification.recordFailedAttempt();

        service.resendEmailVerification(accountId);

        assertThat(verification.getFailedAttemptCount()).isZero();
    }

    @Test
    void resendCannotBypassTheAttemptLimitOfAValidCode() {
        AccountEmailVerification verification = verification(pendingAccount(), Instant.now().plusSeconds(600));
        for (int i = 0; i < 5; i++) verification.recordFailedAttempt();

        assertError(() -> service.resendEmailVerification(accountId), ErrorCode.VERIFICATION_ATTEMPTS_EXCEEDED);
    }

    @Test
    void aResentCodeNeverOutlivesTheRegistration() {
        Account account = pendingAccount();
        Instant createdAt = Instant.now().minus(Duration.ofMinutes(25));
        ReflectionTestUtils.setField(account, "createdAt", createdAt);
        AccountEmailVerification verification = verification(account, Instant.now().minusSeconds(1));

        service.resendEmailVerification(accountId);

        assertThat(verification.getExpiresAt()).isEqualTo(createdAt.plus(Duration.ofMinutes(30)));
    }

    // --- encryption material

    @Test
    void validMaterialActivatesTheAccountAndRevokesTheTokenAfterCommit() {
        Account account = accountReadyForMaterial();

        CompleteRegistrationResponse response = service.uploadEncryptionMaterial("token", new Material().build());

        assertThat(response.status()).isEqualTo(AccountStatus.ACTIVE);
        assertThat(account.getStatus()).isEqualTo(AccountStatus.ACTIVE);
        verify(materials).save(any(AccountEncryptionMaterial.class));
        ArgumentCaptor<AccountSrpCredential> credential = ArgumentCaptor.forClass(AccountSrpCredential.class);
        verify(credentials).save(credential.capture());
        assertThat(credential.getValue().getSrpVerifier()).hasSize(384);
        verify(tokens, never()).revoke(anyString());

        commit();

        verify(tokens).revoke("token");
    }

    @Test
    void aRedisFailureWhileRevokingDoesNotFailTheRegistration() {
        accountReadyForMaterial();
        doThrow(new RedisConnectionFailureException("down")).when(tokens).revoke("token");

        service.uploadEncryptionMaterial("token", new Material().build());

        assertThatCode(this::commit).doesNotThrowAnyException();
    }

    @Test
    void anUnknownTokenIsRefused() {
        assertError(() -> service.uploadEncryptionMaterial("unknown", new Material().build()),
                ErrorCode.REGISTRATION_TOKEN_INVALID);
        verifyNoInteractions(materials, credentials);
    }

    @Test
    void theEmailMustBeVerifiedFirst() {
        pendingAccount();
        when(tokens.findAccountId("token")).thenReturn(Optional.of(accountId));

        assertError(() -> service.uploadEncryptionMaterial("token", new Material().build()), ErrorCode.CONFLICT);
        verify(materials, never()).save(any());
    }

    @Test
    void materialCannotBeUploadedTwice() {
        accountReadyForMaterial();
        when(materials.existsById(accountId)).thenReturn(true);

        assertError(() -> service.uploadEncryptionMaterial("token", new Material().build()), ErrorCode.CONFLICT);
        verify(materials, never()).save(any());
    }

    @Test
    void mismatchedKeysWrongSizesAndOtherSrpSettingsAreRefused() {
        Account account = accountReadyForMaterial();
        Material[] invalid = {
                new Material().with(m -> m.backupKey = bytes(32, 2)),
                new Material().with(m -> m.identityKey = bytes(31, 1)),
                new Material().with(m -> m.salt = bytes(15, 1)),
                new Material().with(m -> m.nonce = bytes(11, 1)),
                new Material().with(m -> m.tag = bytes(15, 1)),
                new Material().with(m -> m.verifier = bytes(383, 1)),
                new Material().with(m -> m.protocol = "SRP-3"),
                new Material().with(m -> m.group = "RFC5054_2048"),
                new Material().with(m -> m.hash = "SHA-1")
        };

        for (Material material : invalid) {
            assertError(() -> service.uploadEncryptionMaterial("token", material.build()), ErrorCode.INVALID_REQUEST);
        }
        verify(materials, never()).save(any());
        verify(credentials, never()).save(any());
        assertThat(account.getStatus()).isEqualTo(AccountStatus.PENDING_REGISTRATION);
    }

    // --- helpers

    private Account pendingAccount() {
        Account account = Account.createPending(EMAIL);
        ReflectionTestUtils.setField(account, "id", accountId);
        ReflectionTestUtils.setField(account, "createdAt", Instant.now());
        when(accounts.findByIdForUpdate(accountId)).thenReturn(Optional.of(account));
        return account;
    }

    private Account accountReadyForMaterial() {
        Account account = pendingAccount();
        account.markEmailVerified(Instant.now());
        when(tokens.findAccountId("token")).thenReturn(Optional.of(accountId));
        return account;
    }

    /** A stored verification for the code 123456 whose resend cooldown has passed. */
    private AccountEmailVerification verification(Account account, Instant expiresAt) {
        AccountEmailVerification verification = AccountEmailVerification.create(
                account, encoder.encode("123456"), expiresAt, Instant.now().minusSeconds(1));
        when(verifications.findForUpdate(accountId)).thenReturn(Optional.of(verification));
        return verification;
    }

    private static PrepareRegistrationRequest signup(String username, String inviteCode) {
        return new PrepareRegistrationRequest("  User@Example.com ", "Ada", "Lovelace", username, inviteCode);
    }

    private void commit() {
        TransactionSynchronizationManager.getSynchronizations().forEach(TransactionSynchronization::afterCommit);
    }

    private void assertNothingSaved() {
        verify(accounts, never()).save(any());
        verify(profiles, never()).save(any());
        verify(verifications, never()).save(any());
        assertThat(TransactionSynchronizationManager.getSynchronizations()).isEmpty();
    }

    private static void assertError(ThrowingCallable call, ErrorCode expected) {
        assertThatThrownBy(call).isInstanceOfSatisfying(ApiException.class,
                exception -> assertThat(exception.getErrorCode()).isEqualTo(expected));
    }

    private static String bytes(int length, int value) {
        byte[] bytes = new byte[length];
        java.util.Arrays.fill(bytes, (byte) value);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    /** A valid upload request whose fields tests can break one at a time. */
    private static class Material {
        String identityKey = bytes(32, 1);
        String backupKey = bytes(32, 1);
        String salt = bytes(16, 1);
        String nonce = bytes(12, 1);
        String tag = bytes(16, 1);
        String verifier = bytes(384, 1);
        String protocol = "SRP-6a";
        String group = "RFC5054_3072";
        String hash = "SHA-256";

        Material with(java.util.function.Consumer<Material> change) {
            change.accept(this);
            return this;
        }

        UploadEncryptionMaterialRequest build() {
            return new UploadEncryptionMaterialRequest(
                    (short) 1,
                    new UploadEncryptionMaterialRequest.EncryptionIdentity("X25519", identityKey),
                    new UploadEncryptionMaterialRequest.PrivateKeyBackup(
                            (short) 1, "X25519+Argon2id+HKDF-SHA256+AES-256-GCM", backupKey,
                            new UploadEncryptionMaterialRequest.Kdf("Argon2id", salt, 65536, 3, 4, 32),
                            new UploadEncryptionMaterialRequest.Cipher("AES-256-GCM", nonce, bytes(48, 1), tag)),
                    new UploadEncryptionMaterialRequest.SrpCredentials(protocol, group, hash, verifier));
        }
    }
}
