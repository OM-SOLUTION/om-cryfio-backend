package com.omcryfio.resource.services;

import com.omcryfio.account.domain.Account;
import com.omcryfio.account.repository.AccountRepository;
import com.omcryfio.common.exception.ApiException;
import com.omcryfio.common.exception.ErrorCode;
import com.omcryfio.resource.domain.FileVersion;
import com.omcryfio.resource.domain.Resource;
import com.omcryfio.resource.domain.enums.FileVersionStatus;
import com.omcryfio.resource.dto.CreateFolderRequest;
import com.omcryfio.resource.dto.CreateFolderResponse;
import com.omcryfio.resource.dto.MoveResourceRequest;
import com.omcryfio.resource.dto.RenameResourceRequest;
import com.omcryfio.resource.dto.RenameResourceResponse;
import com.omcryfio.resource.repository.FileVersionRepository;
import com.omcryfio.resource.repository.ResourceRepository;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Creating folders, renaming and moving. */
class FileActionsTest {

    private final AccountRepository accounts = mock(AccountRepository.class);
    private final ResourceRepository resources = mock(ResourceRepository.class);
    private final FileVersionRepository versions = mock(FileVersionRepository.class);
    private final FolderService folders = new FolderService(accounts, resources);
    private final RenameResourceService renames = new RenameResourceService(resources, versions);
    private final MoveResourceService moves = new MoveResourceService(accounts, resources, versions);

    private final Account owner = withId(Account.createPending("owner@example.com"));

    @BeforeEach
    void setUp() {
        when(accounts.findById(owner.getId())).thenReturn(Optional.of(owner));
        when(accounts.findByIdForUpdate(owner.getId())).thenReturn(Optional.of(owner));
    }

    @Test
    void createsAFolderAtTheRootOrInsideAnOwnedFolder() {
        Resource parent = stored(folder("Docs", null));

        CreateFolderResponse atRoot = folders.createFolder(owner.getId(), new CreateFolderRequest(null, " New "));
        CreateFolderResponse inside = folders.createFolder(owner.getId(), new CreateFolderRequest(parent.getId(), "Sub"));

        assertThat(atRoot.name()).isEqualTo("New");
        assertThat(atRoot.parentFolderId()).isNull();
        assertThat(inside.parentFolderId()).isEqualTo(parent.getId());
    }

    @Test
    void aFolderNeedsAnOwnedFolderAsItsParent() {
        Resource file = stored(file("a.txt"));

        assertError(() -> folders.createFolder(owner.getId(), new CreateFolderRequest(UUID.randomUUID(), "x")),
                ErrorCode.RESOURCE_NOT_FOUND);
        assertError(() -> folders.createFolder(owner.getId(), new CreateFolderRequest(file.getId(), "x")),
                ErrorCode.INVALID_REQUEST);
        verify(resources, never()).save(any());
    }

    @Test
    void renamesAFinishedFileAndItsExtension() {
        Resource file = stored(file("a.txt"));
        active(file);

        RenameResourceResponse response =
                renames.rename(owner.getId(), file.getId(), new RenameResourceRequest("b.PDF"));

        assertThat(response.name()).isEqualTo("b.PDF");
        assertThat(response.fileExtension()).isEqualTo("pdf");
    }

    @Test
    void unfinishedOrForeignFilesCannotBeRenamedOrMoved() {
        Resource file = stored(file("a.txt"));

        assertError(() -> renames.rename(owner.getId(), file.getId(), new RenameResourceRequest("b")),
                ErrorCode.RESOURCE_NOT_FOUND);
        assertError(() -> moves.move(owner.getId(), file.getId(), new MoveResourceRequest(null)),
                ErrorCode.RESOURCE_NOT_FOUND);
        assertError(() -> renames.rename(owner.getId(), UUID.randomUUID(), new RenameResourceRequest("b")),
                ErrorCode.RESOURCE_NOT_FOUND);
        assertThat(file.getName()).isEqualTo("a.txt");
    }

    @Test
    void filesInTheRecycleBinCannotBeRenamedOrMoved() {
        Resource file = stored(file("a.txt"));
        active(file);
        file.moveToRecycleBin(Instant.now());

        assertError(() -> renames.rename(owner.getId(), file.getId(), new RenameResourceRequest("b.txt")),
                ErrorCode.RESOURCE_NOT_FOUND);
        assertError(() -> moves.move(owner.getId(), file.getId(), new MoveResourceRequest(null)),
                ErrorCode.RESOURCE_NOT_FOUND);
        assertThat(file.getName()).isEqualTo("a.txt");
    }

    @Test
    void movesAFileIntoAFolderAndBack() {
        Resource target = stored(folder("Docs", null));
        Resource file = stored(file("a.txt"));
        active(file);

        moves.move(owner.getId(), file.getId(), new MoveResourceRequest(target.getId()));
        assertThat(file.getParentFolder()).isSameAs(target);

        moves.move(owner.getId(), file.getId(), new MoveResourceRequest(null));
        assertThat(file.getParentFolder()).isNull();
    }

    @Test
    void aFolderCannotMoveIntoItselfOrADescendant() {
        Resource top = stored(folder("top", null));
        Resource child = stored(folder("child", top));
        Resource grandchild = stored(folder("grandchild", child));

        for (Resource target : new Resource[]{top, child, grandchild}) {
            assertError(() -> moves.move(owner.getId(), top.getId(), new MoveResourceRequest(target.getId())),
                    ErrorCode.INVALID_REQUEST);
        }
        assertThat(top.getParentFolder()).isNull();
    }

    @Test
    void theDestinationMustBeAnOwnedFolder() {
        Resource source = stored(folder("source", null));
        Resource file = stored(file("a.txt"));

        assertError(() -> moves.move(owner.getId(), source.getId(), new MoveResourceRequest(UUID.randomUUID())),
                ErrorCode.RESOURCE_NOT_FOUND);
        assertError(() -> moves.move(owner.getId(), source.getId(), new MoveResourceRequest(file.getId())),
                ErrorCode.INVALID_REQUEST);
    }

    private Resource folder(String name, Resource parent) {
        return withId(Resource.createFolder(owner, parent, name));
    }

    private Resource file(String name) {
        return withId(Resource.createFile(owner, owner, null, name, Resource.extractFileExtension(name)));
    }

    private Resource stored(Resource resource) {
        when(resources.findByIdAndOwner_Id(resource.getId(), owner.getId())).thenReturn(Optional.of(resource));
        when(resources.findOwnedForUpdate(resource.getId(), owner.getId())).thenReturn(Optional.of(resource));
        return resource;
    }

    private void active(Resource file) {
        FileVersion version = FileVersion.createPending(
                file, 1, "objects/blob", Instant.now(), 10, 20, new byte[32], 1, owner);
        when(versions.findByResource_IdAndStatus(file.getId(), FileVersionStatus.ACTIVE))
                .thenReturn(Optional.of(version));
    }

    private static <T> T withId(T entity) {
        ReflectionTestUtils.setField(entity, "id", UUID.randomUUID());
        return entity;
    }

    private static void assertError(ThrowingCallable call, ErrorCode expected) {
        assertThatThrownBy(call).isInstanceOfSatisfying(ApiException.class,
                exception -> assertThat(exception.getErrorCode()).isEqualTo(expected));
    }
}
