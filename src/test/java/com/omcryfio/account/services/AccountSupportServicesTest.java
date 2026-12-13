package com.omcryfio.account.services;

import com.omcryfio.account.domain.Account;
import com.omcryfio.account.domain.AccountEncryptionMaterial;
import com.omcryfio.account.domain.AccountProfile;
import com.omcryfio.account.dto.AccountEncryptionMaterialResponse;
import com.omcryfio.account.dto.AccountProfileResponse;
import com.omcryfio.account.repository.AccountEncryptionMaterialRepository;
import com.omcryfio.account.repository.AccountProfileRepository;
import com.omcryfio.account.repository.AccountRepository;
import com.omcryfio.common.exception.ApiException;
import com.omcryfio.common.exception.ErrorCode;
import com.omcryfio.resource.domain.enums.FileVersionStatus;
import com.omcryfio.resource.repository.FileVersionRepository;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** The code generator, the cleanup job and the two account lookups. */
class AccountSupportServicesTest {

    private final UUID accountId = UUID.randomUUID();

    @Test
    void verificationCodesAreAlwaysSixDigits() {
        VerificationCodeGenerator generator = new VerificationCodeGenerator();

        for (int i = 0; i < 200; i++) {
            assertThat(generator.generate()).matches("\\d{6}");
        }
    }

    @Test
    void cleanupDeletesRegistrationsOlderThanThirtyMinutes() {
        AccountRepository accounts = mock(AccountRepository.class);
        Instant before = Instant.now();

        new PendingRegistrationCleanupService(accounts).deleteExpiredRegistrations();

        ArgumentCaptor<Instant> cutoff = ArgumentCaptor.forClass(Instant.class);
        verify(accounts).deleteExpiredPendingAccounts(cutoff.capture());
        assertThat(cutoff.getValue())
                .isBetween(before.minus(Duration.ofMinutes(30)), Instant.now().minus(Duration.ofMinutes(30)));
    }

    @Test
    void profileIncludesQuotaAndUsedBytes() {
        AccountProfileRepository profiles = mock(AccountProfileRepository.class);
        FileVersionRepository versions = mock(FileVersionRepository.class);
        Account account = Account.createPending("user@example.com");
        when(profiles.findById(accountId))
                .thenReturn(Optional.of(AccountProfile.create(account, "Ada", "Lovelace", "ada")));
        when(versions.sumEncryptedBytesByOwnerAndStatusIn(accountId, FileVersionStatus.COUNTED_IN_QUOTA))
                .thenReturn(1234L);

        AccountProfileResponse response = new AccountProfileService(profiles, versions).getForAccount(accountId);

        assertThat(response.email()).isEqualTo("user@example.com");
        assertThat(response.username()).isEqualTo("ada");
        assertThat(response.quotaBytes()).isEqualTo(Account.DEFAULT_QUOTA_BYTES);
        assertThat(response.usedBytes()).isEqualTo(1234L);
    }

    @Test
    void encryptionMaterialIsReturnedAsBase64Url() {
        AccountEncryptionMaterialRepository repository = mock(AccountEncryptionMaterialRepository.class);
        byte[] bytes = {(byte) 0xFB, (byte) 0xFF};
        AccountEncryptionMaterial material = AccountEncryptionMaterial.create(
                Account.createPending("user@example.com"), (short) 1, "X25519", bytes, (short) 1, "backup", bytes,
                "Argon2id", bytes, 65536, 3, 4, 32, "AES-256-GCM", bytes, bytes, bytes);
        when(repository.findById(accountId)).thenReturn(Optional.of(material));

        AccountEncryptionMaterialResponse response =
                new AccountEncryptionMaterialService(repository).getForAccount(accountId);

        assertThat(response.encryptionIdentity().publicKey()).isEqualTo("-_8");
        assertThat(response.privateKeyBackup().kdf().salt()).isEqualTo("-_8");
        assertThat(response.privateKeyBackup().cipher().ciphertext()).isEqualTo("-_8");
    }

    @Test
    void missingProfileOrMaterialIsNotFound() {
        assertNotFound(() -> new AccountProfileService(
                mock(AccountProfileRepository.class), mock(FileVersionRepository.class)).getForAccount(accountId));
        assertNotFound(() -> new AccountEncryptionMaterialService(
                mock(AccountEncryptionMaterialRepository.class)).getForAccount(accountId));
    }

    private static void assertNotFound(ThrowingCallable call) {
        assertThatThrownBy(call).isInstanceOfSatisfying(ApiException.class,
                exception -> assertThat(exception.getErrorCode()).isEqualTo(ErrorCode.RESOURCE_NOT_FOUND));
    }
}
