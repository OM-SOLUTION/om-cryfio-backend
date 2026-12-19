package com.omcryfio.security;

import com.omcryfio.common.exception.ApiException;
import com.omcryfio.common.exception.ErrorCode;
import com.omcryfio.security.admin.AdminCaller;
import com.omcryfio.security.admin.AdminKeyProperties;
import com.omcryfio.security.admin.AdminScope;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;

import java.util.Set;

import static com.omcryfio.security.admin.AdminKeys.OPS_KEY;
import static com.omcryfio.security.admin.AdminKeys.OWNER_KEY;
import static com.omcryfio.security.admin.AdminKeys.key;
import static com.omcryfio.security.admin.AdminKeys.sha256;
import static com.omcryfio.security.admin.AdminKeys.verifier;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AdminKeyVerifierTest {

    private final AdminKeyVerifier verifier = verifier();

    @Test
    void identifiesEachKeyWithItsOwnScopes() {
        AdminCaller owner = verifier.authenticated(request(OWNER_KEY)).orElseThrow();
        AdminCaller ops = verifier.authenticated(request(OPS_KEY)).orElseThrow();

        assertThat(owner.keyName()).isEqualTo("owner");
        assertThat(owner.scopes()).containsExactlyInAnyOrder(AdminScope.values());
        assertThat(ops.keyName()).isEqualTo("ops");
        assertThat(ops.scopes()).containsExactly(AdminScope.OPS_MAINTENANCE);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"short", "wrong-key-0123456789-abcdefghijklmnop"})
    void rejectsAMissingOrUnknownKey(String provided) {
        assertThat(verifier.authenticated(request(provided))).isEmpty();
    }

    @Test
    void acceptsBothKeysDuringARotationAndUppercaseHashes() {
        AdminKeyProperties properties = new AdminKeyProperties();
        properties.getKeys().put("owner", key(Set.of(), sha256(OWNER_KEY).toUpperCase(), sha256(OPS_KEY)));
        AdminKeyVerifier rotating = new AdminKeyVerifier(properties);

        assertThat(rotating.authenticated(request(OWNER_KEY))).isPresent();
        assertThat(rotating.authenticated(request(OPS_KEY))).isPresent();
    }

    @Test
    void disablesAKeyWithoutAHash() {
        AdminKeyProperties properties = new AdminKeyProperties();
        properties.getKeys().put("owner", key(Set.of(), "", "  "));

        assertThat(new AdminKeyVerifier(properties).authenticated(request(OWNER_KEY))).isEmpty();
    }

    @Test
    void refusesToStartWithABadHashOrMoreThanTwoHashes() {
        AdminKeyProperties badHash = new AdminKeyProperties();
        badHash.getKeys().put("owner", key(Set.of(), "<hash>"));
        AdminKeyProperties tooMany = new AdminKeyProperties();
        tooMany.getKeys().put("owner", key(Set.of(), sha256("a"), sha256("b"), sha256("c")));

        assertThatThrownBy(() -> new AdminKeyVerifier(badHash)).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> new AdminKeyVerifier(tooMany)).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void cleansTheActingUserAndRequestId() {
        MockHttpServletRequest request = request(OWNER_KEY);
        request.addHeader(AdminKeyVerifier.ACTING_USER_HEADER, " al\nice" + "x".repeat(200));
        request.addHeader(AdminKeyVerifier.REQUEST_ID_HEADER, "not a valid id");

        AdminCaller caller = verifier.authenticated(request).orElseThrow();

        assertThat(caller.actingUser()).startsWith("alice").hasSize(128);
        assertThat(caller.requestId()).isNull();
    }

    @Test
    void allowsOnlyTheScopesOfTheCaller() {
        MockHttpServletRequest request = request(OPS_KEY);
        AdminCaller ops = verifier.authenticated(request).orElseThrow();
        request.setAttribute(AdminKeyVerifier.CALLER_ATTRIBUTE, ops);

        assertThat(verifier.requireScope(request, AdminScope.OPS_MAINTENANCE)).isSameAs(ops);
        assertThat(verifier.requireScope(request, null)).isSameAs(ops);
        assertForbidden(request, AdminScope.STATS_READ);
    }

    @Test
    void refusesARequestThatTheKeyFilterDidNotAccept() {
        assertForbidden(request(OWNER_KEY), AdminScope.OPS_MAINTENANCE);
    }

    private void assertForbidden(MockHttpServletRequest request, AdminScope scope) {
        assertThatThrownBy(() -> verifier.requireScope(request, scope))
                .isInstanceOfSatisfying(ApiException.class,
                        exception -> assertThat(exception.getErrorCode()).isEqualTo(ErrorCode.FORBIDDEN));
    }

    private static MockHttpServletRequest request(String providedKey) {
        MockHttpServletRequest request = new MockHttpServletRequest();
        if (providedKey != null) {
            request.addHeader(AdminKeyVerifier.KEY_HEADER, providedKey);
        }
        return request;
    }
}
