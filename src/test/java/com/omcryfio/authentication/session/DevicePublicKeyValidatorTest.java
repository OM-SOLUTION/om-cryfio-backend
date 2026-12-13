package com.omcryfio.authentication.session;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.jwk.Curve;
import com.nimbusds.jose.jwk.ECKey;
import com.nimbusds.jose.jwk.gen.ECKeyGenerator;
import com.nimbusds.jose.util.Base64URL;
import com.omcryfio.common.exception.ApiException;
import com.omcryfio.common.exception.ErrorCode;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import java.text.ParseException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class DevicePublicKeyValidatorTest {

    private final DevicePublicKeyValidator validator = new DevicePublicKeyValidator();

    @Test
    void keepsOnlyThePublicKeyFields() throws JOSEException, ParseException {
        ECKey key = new ECKeyGenerator(Curve.P_256).keyID("client-chosen").generate().toPublicJWK();

        ECKey stored = ECKey.parse(validator.validate(key.toJSONString()));

        assertThat(stored.getX()).isEqualTo(key.getX());
        assertThat(stored.getY()).isEqualTo(key.getY());
        assertThat(stored.getKeyID()).isNull();
        assertThat(stored.isPrivate()).isFalse();
    }

    @Test
    void rejectsAPrivateKey() throws JOSEException {
        assertRejected(new ECKeyGenerator(Curve.P_256).generate().toJSONString());
    }

    @Test
    void rejectsAnotherCurve() throws JOSEException {
        assertRejected(new ECKeyGenerator(Curve.P_384).generate().toPublicJWK().toJSONString());
    }

    @Test
    void rejectsAPointThatIsNotOnTheCurve() {
        String coordinate = Base64URL.encode(new byte[32]).toString();

        assertRejected("""
                {"kty":"EC","crv":"P-256","x":"%s","y":"%s"}""".formatted(coordinate, coordinate));
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"   ", "not json", "{}", "{\"kty\":\"oct\",\"k\":\"AAAA\"}"})
    void rejectsMissingOrMalformedInput(String jwk) {
        assertRejected(jwk);
    }

    @Test
    void rejectsOversizedInput() throws JOSEException {
        String valid = new ECKeyGenerator(Curve.P_256).generate().toPublicJWK().toJSONString();

        assertRejected(valid + " ".repeat(1025 - valid.length()));
    }

    private void assertRejected(String jwk) {
        assertThatThrownBy(() -> validator.validate(jwk))
                .isInstanceOfSatisfying(ApiException.class,
                        exception -> assertThat(exception.getErrorCode()).isEqualTo(ErrorCode.INVALID_REQUEST));
    }
}
