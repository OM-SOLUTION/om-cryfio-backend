package com.omcryfio.resource.services;

import com.omcryfio.common.exception.ErrorCode;
import com.omcryfio.resource.domain.FileVerificationJob;
import com.omcryfio.resource.domain.FileVersion;
import com.omcryfio.resource.dto.UploadStatusResponse;
import com.omcryfio.resource.dto.UploadStatusResponse.UploadStatus;
import com.omcryfio.resource.repository.FileVerificationJobRepository;
import com.omcryfio.resource.repository.FileVersionRepository;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import static com.omcryfio.resource.services.UploadFixtures.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class UploadStatusServiceTest {

    private final FileVersionRepository versions = mock(FileVersionRepository.class);
    private final FileVerificationJobRepository jobs = mock(FileVerificationJobRepository.class);
    private final UploadStatusService service = new UploadStatusService(versions, jobs);
    private final UUID accountId = UUID.randomUUID();

    @Test
    void reportsEachStoredState() {
        FileVersion pending = stored(pendingVersion(20));
        assertThat(status(pending).status()).isEqualTo(UploadStatus.PENDING_UPLOAD);

        pending.markForCleanup();
        assertThat(status(pending).status()).isEqualTo(UploadStatus.CLEANUP_PENDING);
        pending.markCleaned();
        assertThat(status(pending).status()).isEqualTo(UploadStatus.CLEANED);

        FileVersion active = stored(verifyingVersion(20));
        active.activateVerified(Instant.now());
        assertThat(status(active).status()).isEqualTo(UploadStatus.ACTIVE);
    }

    @Test
    void aVerifyingUploadShowsWhetherItsJobFailed() {
        FileVersion version = stored(verifyingVersion(20));
        FileVerificationJob job = FileVerificationJob.create(version, Instant.now());
        when(jobs.findByFileVersion_Id(version.getId())).thenReturn(Optional.of(job));
        assertThat(status(version).status()).isEqualTo(UploadStatus.VERIFYING);

        job.failVerification(job.claim(Instant.now(), Duration.ofMinutes(1)), Instant.now());

        assertThat(status(version).status()).isEqualTo(UploadStatus.FAILED);
    }

    @Test
    void anotherAccountsUploadIsNotFound() {
        assertError(() -> service.getStatus(accountId, UUID.randomUUID()), ErrorCode.RESOURCE_NOT_FOUND);
    }

    private FileVersion stored(FileVersion version) {
        when(versions.findByIdAndResource_Owner_Id(version.getId(), accountId)).thenReturn(Optional.of(version));
        return version;
    }

    private UploadStatusResponse status(FileVersion version) {
        return service.getStatus(accountId, version.getId());
    }
}
