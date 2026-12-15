package com.omcryfio.authentication;

import com.omcryfio.common.exception.ApiException;
import com.omcryfio.common.exception.ErrorCode;
import org.junit.jupiter.api.Test;

import static com.omcryfio.authentication.DeviceProofs.LOGIN_TYPE;
import static com.omcryfio.authentication.DeviceProofs.claims;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.InstanceOfAssertFactories.type;

class DeviceLoginProofValidatorTest {

    private final DeviceProofVerifier verifier = new DeviceProofVerifier();
    private final DeviceLoginProofValidator validator = new DeviceLoginProofValidator(verifier);
    private final DeviceProofs device = new DeviceProofs();

    @Test
    void acceptsAProofBoundToThisChallengeAndPasswordProof() {
        String proof = proof("challenge", "srp-proof");

        assertThatCode(() -> validate(proof)).doesNotThrowAnyException();
    }

    @Test
    void rejectsAProofMadeForAnotherChallenge() {
        assertRejected(proof("other-challenge", "srp-proof"));
    }

    @Test
    void rejectsAProofMadeForAnotherPasswordProof() {
        assertRejected(proof("challenge", "other-srp-proof"));
    }

    @Test
    void rejectsAProofWithoutTheBindingClaims() {
        assertRejected(device.sign(LOGIN_TYPE, claims()));
    }

    @Test
    void rejectsClaimsOfTheWrongType() {
        assertRejected(device.sign(LOGIN_TYPE, claims().claim("challenge_id", 7)));
    }

    private String proof(String challengeId, String clientProof) {
        return device.sign(LOGIN_TYPE, claims()
                .claim("challenge_id", challengeId)
                .claim("srp_proof_hash", verifier.sha256(clientProof)));
    }

    private void validate(String proof) {
        validator.validate(proof, device.publicJwk(), "challenge", "srp-proof");
    }

    private void assertRejected(String proof) {
        assertThatThrownBy(() -> validate(proof))
                .asInstanceOf(type(ApiException.class))
                .extracting(ApiException::getErrorCode)
                .isEqualTo(ErrorCode.UNAUTHORIZED);
    }
}
