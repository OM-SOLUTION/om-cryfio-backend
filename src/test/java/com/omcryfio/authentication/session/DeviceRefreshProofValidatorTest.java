package com.omcryfio.authentication.session;

import com.nimbusds.jwt.JWTClaimsSet;
import com.omcryfio.authentication.DeviceProofVerifier;
import com.omcryfio.authentication.DeviceProofs;
import com.omcryfio.common.exception.ApiException;
import com.omcryfio.common.exception.ErrorCode;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static com.omcryfio.authentication.DeviceProofs.REFRESH_TYPE;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.InstanceOfAssertFactories.type;

class DeviceRefreshProofValidatorTest {

    private static final String URI = "https://api.example.test/api/v1/auth/refresh";

    private final DeviceProofVerifier verifier = new DeviceProofVerifier();
    private final DeviceRefreshProofValidator validator = new DeviceRefreshProofValidator(URI, verifier);
    private final DeviceProofs device = new DeviceProofs();

    @Test
    void returnsTheProofIdOfAValidProof() {
        String proof = device.sign(REFRESH_TYPE, claims("POST", URI, "token").jwtID("proof-id-0123456789-abcdef"));

        assertThat(validator.validate(proof, device.publicJwk(), "token")).isEqualTo("proof-id-0123456789-abcdef");
    }

    @ParameterizedTest
    @CsvSource({
            "GET, https://api.example.test/api/v1/auth/refresh, token",
            "POST, https://evil.example.test/api/v1/auth/refresh, token",
            "POST, https://api.example.test/api/v1/auth/refresh, other-token"
    })
    void rejectsAProofBoundToAnotherRequest(String method, String uri, String token) {
        String proof = device.sign(REFRESH_TYPE, claims(method, uri, token));

        assertThatThrownBy(() -> validator.validate(proof, device.publicJwk(), "token"))
                .asInstanceOf(type(ApiException.class))
                .extracting(ApiException::getErrorCode)
                .isEqualTo(ErrorCode.UNAUTHORIZED);
    }

    @Test
    void rejectsALoginProofUsedForRefresh() {
        String proof = device.sign(DeviceProofs.LOGIN_TYPE, claims("POST", URI, "token"));

        assertThatThrownBy(() -> validator.validate(proof, device.publicJwk(), "token"))
                .isInstanceOf(ApiException.class);
    }

    private JWTClaimsSet.Builder claims(String method, String uri, String token) {
        return DeviceProofs.claims()
                .claim("htm", method)
                .claim("htu", uri)
                .claim("refresh_token_hash", verifier.sha256(token));
    }
}
