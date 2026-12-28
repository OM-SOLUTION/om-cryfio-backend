package com.omcryfio.resource.services;

import com.omcryfio.account.domain.Account;
import com.omcryfio.common.exception.ApiException;
import com.omcryfio.common.exception.ErrorCode;
import com.omcryfio.resource.domain.FileVersion;
import com.omcryfio.resource.domain.Resource;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Entities with IDs, as they look once loaded from the database. */
final class UploadFixtures {

    static final byte[] SHA256 = new byte[32];

    private UploadFixtures() {
    }

    static Account account() {
        Account account = Account.createPending("owner@example.com");
        account.markEmailVerified(Instant.now());
        account.activate(Instant.now());
        ReflectionTestUtils.setField(account, "id", UUID.randomUUID());
        return account;
    }

    static <T> T withId(T entity) {
        ReflectionTestUtils.setField(entity, "id", UUID.randomUUID());
        return entity;
    }

    static FileVersion pendingVersion(long encryptedSize) {
        Account owner = account();
        Resource file = withId(Resource.createFile(owner, owner, null, "report.pdf", "pdf"));
        return withId(FileVersion.createPending(file, 1, "objects/blob", Instant.now().plusSeconds(60), 10,
                encryptedSize, SHA256, 1, owner));
    }

    static FileVersion verifyingVersion(long encryptedSize) {
        FileVersion version = pendingVersion(encryptedSize);
        version.startVerification("etag");
        return version;
    }

    static void assertError(ThrowingCallable call, ErrorCode expected) {
        assertThatThrownBy(call).isInstanceOfSatisfying(ApiException.class,
                exception -> assertThat(exception.getErrorCode()).isEqualTo(expected));
    }
}
