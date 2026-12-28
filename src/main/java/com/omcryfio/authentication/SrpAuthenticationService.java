package com.omcryfio.authentication;

import com.omcryfio.account.domain.Account;
import com.omcryfio.account.domain.AccountSession;
import com.omcryfio.account.domain.AccountSrpCredential;
import com.omcryfio.account.domain.enums.AccountStatus;
import com.omcryfio.account.repository.AccountRepository;
import com.omcryfio.account.repository.AccountSessionRepository;
import com.omcryfio.account.repository.AccountSrpCredentialRepository;
import com.omcryfio.audit.AuditAction;
import com.omcryfio.audit.AuditService;
import com.omcryfio.authentication.dto.SrpLoginFinishRequest;
import com.omcryfio.authentication.dto.SrpLoginFinishResponse;
import com.omcryfio.authentication.dto.SrpLoginStartRequest;
import com.omcryfio.authentication.dto.SrpLoginStartResponse;
import com.omcryfio.authentication.session.DevicePublicKeyValidator;
import com.omcryfio.authentication.session.SessionTokenService;
import com.omcryfio.authentication.srp.FakeSaltService;
import com.omcryfio.authentication.srp.SrpConfiguration;
import com.omcryfio.authentication.srp.SrpLoginChallengeService;
import com.omcryfio.common.exception.ApiException;
import com.omcryfio.common.exception.ErrorCode;
import com.omcryfio.security.LoginAttemptLimiter;
import lombok.RequiredArgsConstructor;
import org.bouncycastle.crypto.CryptoException;
import org.bouncycastle.crypto.agreement.srp.SRP6Util;
import org.bouncycastle.util.BigIntegers;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigInteger;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.*;

@Service
@RequiredArgsConstructor
public class SrpAuthenticationService {

    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    private static final String KDF_ALGORITHM = "Argon2id";
    private static final int KDF_MEMORY_KIB = 65536;
    private static final int KDF_ITERATIONS = 3;
    private static final int KDF_PARALLELISM = 4;
    private static final int KDF_OUTPUT_BYTES = 32;

    private final AccountRepository accountRepository;
    private final AccountSrpCredentialRepository accountSrpCredentialRepository;
    private final FakeSaltService fakeSaltService;
    private final SrpLoginChallengeService srpLoginChallengeService;
    private final AccountSessionRepository accountSessionRepository;
    private final SessionTokenService sessionTokenService;
    private final DevicePublicKeyValidator devicePublicKeyValidator;
    private final DeviceLoginProofValidator deviceLoginProofValidator;
    private final LoginAttemptLimiter loginAttemptLimiter;
    private final AuditService auditService;

    public SrpLoginStartResponse start(SrpLoginStartRequest request) {
        String normalizedEmail = normalizedEmail(request.email());
        if (loginAttemptLimiter.isBlocked(normalizedEmail)) {
            throw loginAttemptsExceeded();
        }
        byte[] clientPublicValueBytes = decodePublicValue(request.clientPublicValue());

        BigInteger clientPublicValue = validateClientPublicValue(clientPublicValueBytes);

        LoginMaterial loginMaterial = findLoginMaterial(normalizedEmail);

        BigInteger verifier = new BigInteger(1, loginMaterial.srpVerifier());

        BigInteger serverPrivateValue = SRP6Util.generatePrivateValue(
                SrpConfiguration.newDigest(),
                SrpConfiguration.GROUP.getN(),
                SrpConfiguration.GROUP.getG(),
                SECURE_RANDOM
        );

        BigInteger multiplier = SRP6Util.calculateK(
                SrpConfiguration.newDigest(),
                SrpConfiguration.GROUP.getN(),
                SrpConfiguration.GROUP.getG()
        );

        BigInteger serverPublicValue = multiplier
                .multiply(verifier)
                .mod(SrpConfiguration.GROUP.getN())
                .add(SrpConfiguration.GROUP.getG().modPow(serverPrivateValue, SrpConfiguration.GROUP.getN()))
                .mod(SrpConfiguration.GROUP.getN());

        String challengeId = srpLoginChallengeService.create(
                loginMaterial.accountId(),
                normalizedEmail,
                toFixedLengthBytes(clientPublicValue),
                toFixedLengthBytes(serverPrivateValue),
                toFixedLengthBytes(serverPublicValue)
        );

        return new SrpLoginStartResponse(
                challengeId,
                encode(loginMaterial.passwordKdfSalt()),
                loginMaterial.passwordKdfMemoryKiB(),
                loginMaterial.passwordKdfIterations(),
                loginMaterial.passwordKdfParallelism(),
                loginMaterial.passwordKdfOutputBytes(),
                encode(toFixedLengthBytes(serverPublicValue))
        );
    }

    @Transactional(noRollbackFor = AccountSuspendedException.class)
    public SrpLoginFinishResponse finish(SrpLoginFinishRequest request) {
        SrpLoginChallengeService.Challenge challenge = srpLoginChallengeService.consume(request.challengeId())
                .orElseThrow(this::invalidCredentials);
        if (loginAttemptLimiter.isBlocked(challenge.normalizedEmail())) {
            throw loginAttemptsExceeded();
        }
        final SrpLoginFinishResponse response;
        try {
            response = completeLogin(challenge, request);
        } catch (ApiException exception) {
            if (exception.getErrorCode() == ErrorCode.UNAUTHORIZED) {
                loginAttemptLimiter.recordFailure(challenge.normalizedEmail());
            }
            throw exception;
        }
        loginAttemptLimiter.reset(challenge.normalizedEmail());
        return response;
    }

    private SrpLoginFinishResponse completeLogin(
            SrpLoginChallengeService.Challenge challenge,
            SrpLoginFinishRequest request
    ) {
        if (challenge.accountId() == null) {
            throw invalidCredentials();
        }

        Account account = accountRepository.findByIdForUpdate(challenge.accountId())
                .filter(value ->
                        value.getStatus() == AccountStatus.SUSPENDED ||
                                value.isLoginAllowed(Instant.now())
                ).orElseThrow(this::invalidCredentials);

        AccountSrpCredential credential = accountSrpCredentialRepository.findById(account.getId())
                .orElseThrow(this::invalidCredentials);

        BigInteger clientPublicValue = new BigInteger(1, decodeBase64Url(challenge.clientPublicValue(), "Stored SRP client public value", SrpConfiguration.VERIFIER_BYTES));

        BigInteger serverPrivateValue = new BigInteger(1, decodeBase64Url(challenge.serverPrivateValue(), "Stored SRP server private value", SrpConfiguration.VERIFIER_BYTES));

        BigInteger serverPublicValue = new BigInteger(1, decodeBase64Url(challenge.serverPublicValue(), "Stored SRP server public value", SrpConfiguration.VERIFIER_BYTES));

        BigInteger verifier = new BigInteger(1, credential.getSrpVerifier());

        BigInteger scramblingParameter = SRP6Util.calculateU(
                SrpConfiguration.newDigest(),
                SrpConfiguration.GROUP.getN(),
                clientPublicValue,
                serverPublicValue
        );

        BigInteger sharedSecret = verifier
                .modPow(scramblingParameter, SrpConfiguration.GROUP.getN())
                .multiply(clientPublicValue)
                .mod(SrpConfiguration.GROUP.getN())
                .modPow(serverPrivateValue, SrpConfiguration.GROUP.getN());

        byte[] submittedClientProof = decodeBase64Url(
                request.clientProof(),
                "SRP client proof",
                SrpConfiguration.PROOF_BYTES
        );

        BigInteger expectedClientProof = SRP6Util.calculateM1(
                SrpConfiguration.newDigest(),
                SrpConfiguration.GROUP.getN(),
                clientPublicValue,
                serverPublicValue,
                sharedSecret
        );

        if (!MessageDigest.isEqual(toProofBytes(expectedClientProof), submittedClientProof)) {
            throw invalidCredentials();
        }
        String validatedDeviceKey = devicePublicKeyValidator.validate((request.devicePublicJwk()));

        deviceLoginProofValidator.validate(
                request.deviceLoginProof(),
                validatedDeviceKey,
                request.challengeId(),
                request.clientProof()
        );

        BigInteger serverProof = SRP6Util.calculateM2(
                SrpConfiguration.newDigest(),
                SrpConfiguration.GROUP.getN(),
                clientPublicValue,
                expectedClientProof,
                sharedSecret
        );
        if (account.getStatus() == AccountStatus.DELETION_PENDING) {
            boolean applyDeferredSuspension = account.isSuspendOnReactivation();
            account.cancelDeletion();
            if (applyDeferredSuspension) {
                auditService.recordSystem(
                        AuditAction.ACCOUNT_DEFERRED_SUSPENSION_APPLIED,
                        account.getId(),
                        Map.of()
                );
            }
        }
        if (account.getStatus() == AccountStatus.SUSPENDED) {
            throw new AccountSuspendedException();
        }
        Instant now = Instant.now();

        accountRepository.updateLastLoginAt(account.getId(), now);

        SessionTokenService.RefreshToken refreshToken =
                sessionTokenService.createRefreshToken(now);

        AccountSession session = AccountSession.create(
                account,
                refreshToken.hash(),
                request.deviceName(),
                refreshToken.expiresAt(),
                validatedDeviceKey
        );

        accountSessionRepository.save(session);


        String accessToken = sessionTokenService.createAccessToken(
                account.getId(),
                session.getId(),
                now
        );

        return new SrpLoginFinishResponse(
                encode(toProofBytes(serverProof)),
                accessToken,
                refreshToken.value()
        );
    }


    private LoginMaterial findLoginMaterial(String normalizedEmail) {
        Optional<Account> account = accountRepository.findByEmail(normalizedEmail);

        if (
                account.isEmpty() ||
                (
                    account.get().getStatus() != AccountStatus.SUSPENDED &&
                    !account.get().isLoginAllowed(Instant.now())
                )
        ) {
            return fakeLoginMaterial(normalizedEmail);
        }

        Optional<AccountSrpCredential> credential = accountSrpCredentialRepository.findById(account.get().getId());

        if (credential.isEmpty()) {
            return fakeLoginMaterial(normalizedEmail);
        }

        AccountSrpCredential value = credential.get();

        return new LoginMaterial(
                account.get().getId(),
                value.getPasswordKdfSalt(),
                value.getPasswordKdfMemoryKiB(),
                value.getPasswordKdfIterations(),
                value.getPasswordKdfParallelism(),
                value.getPasswordKdfOutputBytes(),
                value.getSrpVerifier()
        );
    }

    private LoginMaterial fakeLoginMaterial(String normalizedEmail) {
        return new LoginMaterial(
                null,
                fakeSaltService.derive(normalizedEmail),
                KDF_MEMORY_KIB,
                KDF_ITERATIONS,
                KDF_PARALLELISM,
                KDF_OUTPUT_BYTES,
                toFixedLengthBytes(SrpConfiguration.GROUP.getG())
        );
    }

    private BigInteger validateClientPublicValue(byte[] value) {
        try {
            return SRP6Util.validatePublicValue(SrpConfiguration.GROUP.getN(), new BigInteger(1, value));
        } catch (CryptoException exception) {
            throw new ApiException(ErrorCode.INVALID_REQUEST, "Invalid SRP client public value");
        }
    }

    private byte[] decodePublicValue(String value) {
        try {
            byte[] decoded = Base64.getUrlDecoder().decode(value);

            if (decoded.length != SrpConfiguration.VERIFIER_BYTES) {
                throw new ApiException(ErrorCode.INVALID_REQUEST, "SRP client public value must contain exactly " + SrpConfiguration.VERIFIER_BYTES + " bytes");
            }

            return decoded;
        } catch (IllegalArgumentException exception) {
            throw new ApiException(ErrorCode.INVALID_REQUEST, "SRP client public value must be valid Base64URL");
        }
    }

    private static byte[] toFixedLengthBytes(BigInteger value) {
        return BigIntegers.asUnsignedByteArray(SrpConfiguration.VERIFIER_BYTES, value);
    }

    private static String encode(byte[] value) {
        return Base64.getUrlEncoder()
                .withoutPadding()
                .encodeToString(value);
    }

    private static String normalizedEmail(String email) {
        return email.trim().toLowerCase(Locale.ROOT);
    }

    private byte[] decodeBase64Url(String value, String fieldName, int expectedBytes) {
        try {
            byte[] decoded = Base64.getUrlDecoder().decode(value);
            if (decoded.length != expectedBytes) {
                throw invalidCredentials();
            }
            return decoded;
        } catch (IllegalArgumentException exception) {
            throw invalidCredentials();
        }
    }

    private static byte[] toProofBytes(BigInteger value) {
        return BigIntegers.asUnsignedByteArray(SrpConfiguration.PROOF_BYTES, value);
    }

    private ApiException invalidCredentials() {
        return new ApiException(ErrorCode.UNAUTHORIZED, "Invalid email or password");
    }

    private ApiException loginAttemptsExceeded() {
        return new ApiException(ErrorCode.LOGIN_ATTEMPTS_EXCEEDED, "Too many failed login attempts. Please try again later");
    }

    private record LoginMaterial(
            UUID accountId,
            byte[] passwordKdfSalt,
            int passwordKdfMemoryKiB,
            int passwordKdfIterations,
            int passwordKdfParallelism,
            int passwordKdfOutputBytes,
            byte[] srpVerifier
    ) {
    }

    private static final class AccountSuspendedException extends ApiException {
        private AccountSuspendedException() {
            super(ErrorCode.ACCOUNT_SUSPENDED);
        }
    }
}