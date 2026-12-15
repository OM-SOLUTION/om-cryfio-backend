package com.omcryfio.resource.domain;

import com.omcryfio.account.domain.Account;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ResourceTest {

    private static final Instant DELETED_AT = Instant.parse("2030-01-01T00:00:00Z");
    private static final Instant RETENTION_END = DELETED_AT.plus(Resource.RECYCLE_BIN_RETENTION);

    private final Account owner = Account.createPending("owner@example.com");

    @Test
    void trimsNames() {
        assertThat(Resource.createFolder(owner, null, "  Docs  ").getName()).isEqualTo("Docs");
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = "   ")
    void rejectsMissingName(String name) {
        assertThatThrownBy(() -> Resource.createFolder(owner, null, name))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void limitsNamesTo255Characters() {
        assertThat(Resource.createFolder(owner, null, "a".repeat(255)).getName()).hasSize(255);
        assertThatThrownBy(() -> Resource.createFolder(owner, null, "a".repeat(256)))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @ParameterizedTest
    @CsvSource({
            "report.pdf, pdf",
            "archive.tar.GZ, gz",
            "' photo.JPG ', jpg",
            ".env,",
            "noextension,",
            "trailing.,"
    })
    void extractsFileExtension(String fileName, String expected) {
        assertThat(Resource.extractFileExtension(fileName)).isEqualTo(expected);
    }

    @Test
    void renamingAFileUpdatesItsExtension() {
        Resource file = file();

        file.rename("notes.TXT", owner);

        assertThat(file.getName()).isEqualTo("notes.TXT");
        assertThat(file.getFileExtension()).isEqualTo("txt");
    }

    @Test
    void renamingAFolderNeverGivesItAnExtension() {
        Resource folder = Resource.createFolder(owner, null, "Docs");

        folder.rename("backup.old", owner);

        assertThat(folder.getFileExtension()).isNull();
    }

    @Test
    void movesIntoAFolderAndBackToRoot() {
        Resource file = file();
        Resource folder = Resource.createFolder(owner, null, "Docs");

        file.moveTo(folder, owner);
        assertThat(file.getParentFolder()).isSameAs(folder);

        file.moveTo(null, owner);
        assertThat(file.getParentFolder()).isNull();
    }

    @Test
    void cannotMoveIntoAFile() {
        assertThatThrownBy(() -> Resource.createFolder(owner, null, "Docs").moveTo(file(), owner))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void onlyFilesGoToTheRecycleBin() {
        Resource folder = Resource.createFolder(owner, null, "Docs");

        assertThatThrownBy(() -> folder.moveToRecycleBin(DELETED_AT)).isInstanceOf(IllegalStateException.class);
        assertThat(folder.isInRecycleBin()).isFalse();
    }

    @Test
    void binnedFileCanBeRestoredButNotBinnedTwice() {
        Resource file = binnedFile();

        assertThatThrownBy(() -> file.moveToRecycleBin(DELETED_AT)).isInstanceOf(IllegalStateException.class);
        file.restoreFromRecycleBin();

        assertThat(file.isInRecycleBin()).isFalse();
        assertThatThrownBy(file::restoreFromRecycleBin).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void automaticPurgeWaitsForTheRetentionPeriod() {
        Resource file = binnedFile();

        assertThatThrownBy(() -> file.startPurge(RETENTION_END.minusMillis(1)))
                .isInstanceOf(IllegalStateException.class);
        file.startPurge(RETENTION_END);

        assertThat(file.getPurgeStartedAt()).isEqualTo(RETENTION_END);
    }

    @Test
    void immediatePurgeSkipsRetentionButStillRequiresTheBin() {
        Resource file = binnedFile();

        file.startPurgeImmediately(DELETED_AT);

        assertThat(file.getPurgeStartedAt()).isEqualTo(DELETED_AT);
        assertThatThrownBy(() -> file().startPurgeImmediately(DELETED_AT))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void purgingFileCannotBeRestoredOrPurgedAgain() {
        Resource file = binnedFile();
        file.startPurgeImmediately(DELETED_AT);

        assertThatThrownBy(file::restoreFromRecycleBin).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> file.startPurge(RETENTION_END)).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> file.startPurgeImmediately(RETENTION_END))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void purgeAttemptsAreRecordedOnlyAfterPurgeStarts() {
        Resource file = binnedFile();
        assertThatThrownBy(() -> file.recordPurgeAttempt(DELETED_AT)).isInstanceOf(IllegalStateException.class);

        file.startPurgeImmediately(DELETED_AT);
        file.recordPurgeAttempt(RETENTION_END);

        assertThat(file.getPurgeLastAttemptAt()).isEqualTo(RETENTION_END);
    }

    private Resource file() {
        return Resource.createFile(owner, owner, null, "report.pdf", "pdf");
    }

    private Resource binnedFile() {
        Resource file = file();
        file.moveToRecycleBin(DELETED_AT);
        return file;
    }
}
