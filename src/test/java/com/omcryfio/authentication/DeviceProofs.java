package com.omcryfio.authentication;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JOSEObjectType;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.ECDSASigner;
import com.nimbusds.jose.jwk.Curve;
import com.nimbusds.jose.jwk.ECKey;
import com.nimbusds.jose.jwk.gen.ECKeyGenerator;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;

import java.time.Instant;
import java.util.Date;
import java.util.UUID;

/** A client device for tests: a real P-256 key that signs real proofs. */
public class DeviceProofs {

    public static final String LOGIN_TYPE = "omcryfio-device-login+jwt";
    public static final String REFRESH_TYPE = "omcryfio-device-refresh+jwt";

    private final ECKey key;

    public DeviceProofs() {
        try {
            key = new ECKeyGenerator(Curve.P_256).generate();
        } catch (JOSEException exception) {
            throw new IllegalStateException(exception);
        }
    }

    public String publicJwk() {
        return key.toPublicJWK().toJSONString();
    }

    /** Claims that pass the generic checks; tests add to or override them. */
    public static JWTClaimsSet.Builder claims() {
        return new JWTClaimsSet.Builder()
                .issueTime(Date.from(Instant.now()))
                .jwtID(UUID.randomUUID().toString());
    }

    public String sign(String type, JWTClaimsSet.Builder claims) {
        return sign(new JWSHeader.Builder(JWSAlgorithm.ES256).type(new JOSEObjectType(type)).build(), claims);
    }

    public String sign(JWSHeader header, JWTClaimsSet.Builder claims) {
        try {
            SignedJWT proof = new SignedJWT(header, claims.build());
            proof.sign(new ECDSASigner(key));
            return proof.serialize();
        } catch (JOSEException exception) {
            throw new IllegalStateException(exception);
        }
    }
}
