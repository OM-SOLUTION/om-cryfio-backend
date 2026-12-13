package com.omcryfio.authentication;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JOSEObjectType;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.MACSigner;
import com.nimbusds.jwt.SignedJWT;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import java.time.Instant;
import java.util.Date;
import java.util.Set;

import static com.omcryfio.authentication.DeviceProofs.LOGIN_TYPE;
import static com.omcryfio.authentication.DeviceProofs.claims;
import static org.assertj.core.api.Assertions.assertThat;

class DeviceProofVerifierTest {

    private final DeviceProofVerifier verifier = new DeviceProofVerifier();
    private final DeviceProofs device = new DeviceProofs();

    @Test
    void acceptsAProofSignedByTheRegisteredKey() {
        String proof = device.sign(LOGIN_TYPE, claims().claim("custom", "value"));

        assertThat(verify(proof)).hasValueSatisfying(
                claims -> assertThat(claims.getClaim("custom")).isEqualTo("value"));
    }

    @Test
    void rejectsAProofSignedByAnotherKey() {
        assertThat(verify(new DeviceProofs().sign(LOGIN_TYPE, claims()))).isEmpty();
    }

    @Test
    void rejectsATamperedPayload() {
        String[] original = device.sign(LOGIN_TYPE, claims()).split("\\.");
        String[] other = device.sign(LOGIN_TYPE, claims()).split("\\.");

        assertThat(verify(original[0] + "." + other[1] + "." + original[2])).isEmpty();
    }

    @Test
    void rejectsAnotherAlgorithm() throws JOSEException {
        SignedJWT proof = new SignedJWT(
                new JWSHeader.Builder(JWSAlgorithm.HS256).type(new JOSEObjectType(LOGIN_TYPE)).build(),
                claims().build());
        proof.sign(new MACSigner(new byte[32]));

        assertThat(verify(proof.serialize())).isEmpty();
    }

    @Test
    void rejectsAMissingOrDifferentType() {
        assertThat(verify(device.sign(DeviceProofs.REFRESH_TYPE, claims()))).isEmpty();
        assertThat(verify(device.sign(new JWSHeader.Builder(JWSAlgorithm.ES256).build(), claims()))).isEmpty();
    }

    @Test
    void rejectsCriticalHeaderParameters() {
        JWSHeader header = new JWSHeader.Builder(JWSAlgorithm.ES256)
                .type(new JOSEObjectType(LOGIN_TYPE))
                .criticalParams(Set.of("exp"))
                .customParam("exp", 1)
                .build();

        assertThat(verify(device.sign(header, claims()))).isEmpty();
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"too-short", "has spaces but is long enough to pass"})
    void rejectsAMissingOrMalformedProofId(String proofId) {
        assertThat(verify(device.sign(LOGIN_TYPE, claims().jwtID(proofId)))).isEmpty();
    }

    @Test
    void rejectsAProofWithoutAnIssueTime() {
        assertThat(verify(device.sign(LOGIN_TYPE, claims().issueTime(null)))).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(longs = {-45, 20})
    void acceptsAnIssueTimeInsideTheAllowedWindow(long offsetSeconds) {
        assertThat(verify(proofIssuedAt(offsetSeconds))).isPresent();
    }

    @ParameterizedTest
    @ValueSource(longs = {-90, 60})
    void rejectsAnIssueTimeOutsideTheAllowedWindow(long offsetSeconds) {
        assertThat(verify(proofIssuedAt(offsetSeconds))).isEmpty();
    }

    @Test
    void rejectsMissingOrUnreadableInput() {
        assertThat(verifier.verify(null, device.publicJwk(), LOGIN_TYPE)).isEmpty();
        assertThat(verifier.verify("not-a-jwt", device.publicJwk(), LOGIN_TYPE)).isEmpty();
        String proof = device.sign(LOGIN_TYPE, claims());
        assertThat(verifier.verify(proof, null, LOGIN_TYPE)).isEmpty();
        assertThat(verifier.verify(proof, " ", LOGIN_TYPE)).isEmpty();
        assertThat(verifier.verify(proof, "not-a-key", LOGIN_TYPE)).isEmpty();
    }

    private String proofIssuedAt(long offsetSeconds) {
        return device.sign(LOGIN_TYPE, claims().issueTime(Date.from(Instant.now().plusSeconds(offsetSeconds))));
    }

    private java.util.Optional<com.nimbusds.jwt.JWTClaimsSet> verify(String proof) {
        return verifier.verify(proof, device.publicJwk(), LOGIN_TYPE);
    }
}
