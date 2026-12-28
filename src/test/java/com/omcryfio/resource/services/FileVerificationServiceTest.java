package com.omcryfio.resource.services;

import com.omcryfio.account.domain.Account;
import com.omcryfio.account.repository.AccountRepository;
import com.omcryfio.common.exception.ErrorCode;
import com.omcryfio.resource.domain.FileVerificationJob;
import com.omcryfio.resource.domain.FileVersion;
import com.omcryfio.resource.domain.enums.FileVersionStatus;
import com.omcryfio.resource.repository.FileVerificationJobRepository;
import com.omcryfio.resource.repository.FileVersionRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import static com.omcryfio.resource.services.UploadFixtures.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class FileVerificationServiceTest {

    private final AccountRepository accounts = mock(AccountRepository.class);
    private final FileVersionRepository versions = mock(FileVersionRepository.class);
    private final FileVerificationJobRepository jobs = mock(FileVerificationJobRepository.class);
    private final FileVerificationService service = new FileVerificationService(versions, jobs, accounts);
    private final Account owner = account();
    private final UUID accountId = owner.getId();

    @BeforeEach
    void setUp() {
        when(accounts.findByIdForUpdate(accountId)).thenReturn(Optional.of(owner));
    }

    @Test
    void startingMovesTheUploadToVerifyingAndCreatesOneJob() {
        FileVersion version = stored(pendingVersion(100));

        assertThat(start(version, "objects/blob", 100, "etag").status()).isEqualTo(FileVersionStatus.VERIFYING);

        assertThat(version.getVerificationEtag()).isEqualTo("etag");
        verify(jobs).save(any(FileVerificationJob.class));
    }

    @Test
    void repeatingTheSameRequestCreatesNoSecondJob() {
        FileVersion version = stored(verifyingVersion(100));
        job(version);

        assertThat(start(version, "objects/blob", 100, "etag").status()).isEqualTo(FileVersionStatus.VERIFYING);
        verify(jobs, never()).save(any());
    }

    @Test
    void refusesADifferentBlobStateWhileVerifying() {
        FileVersion version = stored(verifyingVersion(100));
        job(version);

        assertError(() -> start(version, "objects/blob", 100, "other-etag"), ErrorCode.CONFLICT);
    }

    @Test
    void refusesWhenTheUploadChangedSinceItWasChecked() {
        FileVersion version = stored(pendingVersion(100));

        assertError(() -> start(version, "objects/other", 100, "etag"), ErrorCode.CONFLICT);
        assertError(() -> start(version, "objects/blob", 99, "etag"), ErrorCode.CONFLICT);
        assertThat(version.getStatus()).isEqualTo(FileVersionStatus.PENDING_UPLOAD);
        verify(jobs, never()).save(any());
    }

    @Test
    void anActiveUploadIsLeftAsItIs() {
        FileVersion version = stored(verifyingVersion(100));
        version.activateVerified(Instant.now());

        assertThat(start(version, "objects/blob", 100, "etag").status()).isEqualTo(FileVersionStatus.ACTIVE);
        verify(jobs, never()).save(any());
    }

    @Test
    void aFailedVerificationIsReportedAsAConflict() {
        FileVersion version = stored(verifyingVersion(100));
        FileVerificationJob job = job(version);
        job.failVerification(job.claim(Instant.now(), java.time.Duration.ofMinutes(1)), Instant.now());

        assertError(() -> service.getUploadSnapshot(accountId, version.getId()), ErrorCode.CONFLICT);
        assertError(() -> start(version, "objects/blob", 100, "etag"), ErrorCode.CONFLICT);
    }

    @Test
    void aSuspendedAccountCannotStartVerification() {
        FileVersion version = stored(pendingVersion(100));
        owner.requestSuspension();

        assertError(() -> start(version, "objects/blob", 100, "etag"), ErrorCode.UNAUTHORIZED);

        assertThat(version.getStatus()).isEqualTo(FileVersionStatus.PENDING_UPLOAD);
        verify(jobs, never()).save(any());
    }

    @Test
    void anotherAccountsUploadIsNotFound() {
        assertError(() -> service.getUploadSnapshot(accountId, UUID.randomUUID()), ErrorCode.RESOURCE_NOT_FOUND);
    }

    private FileVersion stored(FileVersion version) {
        when(versions.findForUpdate(version.getId(), accountId)).thenReturn(Optional.of(version));
        when(versions.findByIdAndResource_Owner_Id(version.getId(), accountId)).thenReturn(Optional.of(version));
        return version;
    }

    private FileVerificationJob job(FileVersion version) {
        FileVerificationJob job = FileVerificationJob.create(version, Instant.now());
        when(jobs.findByFileVersion_Id(version.getId())).thenReturn(Optional.of(job));
        return job;
    }

    private com.omcryfio.resource.dto.CompleteUploadResponse start(
            FileVersion version, String blob, long size, String etag) {
        return service.startVerification(accountId, version.getId(), blob, size, etag);
    }
}
