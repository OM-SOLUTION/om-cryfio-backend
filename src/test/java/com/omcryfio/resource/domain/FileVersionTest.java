package com.omcryfio.resource.domain;

import com.omcryfio.account.domain.Account;
import com.omcryfio.resource.domain.enums.FileVersionStatus;
import org.junit.jupiter.api.Test;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class FileVersionTest {

    private static final Instant NOW = Instant.parse("2030-01-01T00:00:00Z");

    private final Account owner = Account.createPending("owner@example.com");
    private final Resource file = Resource.createFile(owner, owner, null, "report.pdf", "pdf");

    @Test
    void startsAsATrackedPendingUpload() {
        FileVersion version = pending();

        assertThat(version.getStatus()).isEqualTo(FileVersionStatus.PENDING_UPLOAD);
        assertThat(version.isUploadUrlExpiryTracked()).isTrue();
    }

    @Test
    void rejectsInvalidMetadata() {
        assertRejected(file, 0, "key", 10, 20, new byte[32], 1);
        assertRejected(file, 1, " ", 10, 20, new byte[32], 1);
        assertRejected(file, 1, "k".repeat(256), 10, 20, new byte[32], 1);
        assertRejected(file, 1, "key", -1, 20, new byte[32], 1);
        assertRejected(file, 1, "key", 10, 0, new byte[32], 1);
        assertRejected(file, 1, "key", 10, 20, new byte[31], 1);
        assertRejected(file, 1, "key", 10, 20, new byte[32], 0);
        assertRejected(Resource.createFolder(owner, null, "Docs"), 1, "key", 10, 20, new byte[32], 1);
    }

    @Test
    void movesFromPendingThroughVerifyingToActive() {
        FileVersion version = pending();

        version.startVerification("etag");
        assertThat(version.getStatus()).isEqualTo(FileVersionStatus.VERIFYING);
        assertThat(version.getVerificationEtag()).isEqualTo("etag");

        version.activateVerified(NOW);
        assertThat(version.getStatus()).isEqualTo(FileVersionStatus.ACTIVE);
        assertThat(version.getActivatedAt()).isEqualTo(NOW);
    }

    @Test
    void cannotBeActivatedWithoutVerification() {
        FileVersion version = pending();

        assertThatThrownBy(() -> version.activateVerified(NOW)).isInstanceOf(IllegalStateException.class);
        assertThat(version.getStatus()).isEqualTo(FileVersionStatus.PENDING_UPLOAD);
    }

    @Test
    void rejectsAnUnusableEtag() {
        assertThatThrownBy(() -> pending().startVerification(null)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> pending().startVerification(" ")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> pending().startVerification("e".repeat(256)))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void failedVerificationGoesToCleanup() {
        FileVersion version = pending();
        version.startVerification("etag");

        version.markVerificationFailed();

        assertThat(version.getStatus()).isEqualTo(FileVersionStatus.CLEANUP_PENDING);
    }

    @Test
    void abandonedUploadIsMarkedThenCleaned() {
        FileVersion version = pending();
        assertThatThrownBy(version::markCleaned).isInstanceOf(IllegalArgumentException.class);

        version.markForCleanup();
        version.markCleaned();

        assertThat(version.getStatus()).isEqualTo(FileVersionStatus.CLEANED);
    }

    @Test
    void activeVersionCannotBeSentToCleanup() {
        FileVersion version = pending();
        version.startVerification("etag");
        version.activateVerified(NOW);

        assertThatThrownBy(version::markForCleanup).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(version::markVerificationFailed).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void clientActivityNeverMovesBackwards() {
        FileVersion version = pending();

        version.recordClientActivity(NOW);
        version.recordClientActivity(NOW.minusSeconds(60));

        assertThat(version.getLastClientActivityAt()).isEqualTo(NOW);
    }

    @Test
    void renewingUrlsOnlyExtendsTheExpiry() {
        FileVersion version = pending();

        version.recordIssueUploadUrls(NOW.minusSeconds(60), NOW);
        assertThat(version.getUploadUrlExpiresAt()).isEqualTo(NOW);

        version.recordIssueUploadUrls(NOW.plusSeconds(60), NOW);
        assertThat(version.getUploadUrlExpiresAt()).isEqualTo(NOW.plusSeconds(60));
    }

    @Test
    void cleanupAttemptsNeedPendingCleanupAndNeverMoveBackwards() {
        FileVersion version = pending();
        assertThatThrownBy(() -> version.recordCleanupAttempt(NOW)).isInstanceOf(IllegalStateException.class);
        version.markForCleanup();

        version.recordCleanupAttempt(NOW);
        version.recordCleanupAttempt(NOW.minusSeconds(60));

        assertThat(version.getLastCleanupAttemptAt()).isEqualTo(NOW);
        assertThatThrownBy(() -> version.recordClientActivity(NOW)).isInstanceOf(IllegalStateException.class);
    }

    private FileVersion pending() {
        return FileVersion.createPending(file, 1, "objects/key", NOW, 10, 20, new byte[32], 1, owner);
    }

    private void assertRejected(Resource resource, int versionNumber, String key, long plaintextSize,
                                long encryptedSize, byte[] sha256, int chunkCount) {
        assertThatThrownBy(() -> FileVersion.createPending(
                resource, versionNumber, key, NOW, plaintextSize, encryptedSize, sha256, chunkCount, owner))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
