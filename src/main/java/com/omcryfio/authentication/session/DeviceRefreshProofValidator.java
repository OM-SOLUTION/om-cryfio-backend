package com.omcryfio.authentication.session;


import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.crypto.ECDSAVerifier;
import com.nimbusds.jose.jwk.ECKey;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import com.omcryfio.authentication.DeviceProofVerifier;
import com.omcryfio.common.exception.ApiException;
import com.omcryfio.common.exception.ErrorCode;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.text.ParseException;
import java.time.Instant;
import java.util.Base64;
import java.util.Date;



@Component
public class DeviceRefreshProofValidator {
    private static final String PROOF_TYPE = "omcryfio-device-refresh+jwt";
    private final String refreshProofUri;
    private final DeviceProofVerifier deviceProofVerifier;

    public DeviceRefreshProofValidator(
            @Value("${omcryfio.auth.refresh-proof-uri}") String refreshProofUri,
            DeviceProofVerifier deviceProofVerifier

    ){
        this.refreshProofUri = refreshProofUri;
        this.deviceProofVerifier = deviceProofVerifier;
    }

    public String validate(String compactProof,String storedPublicJwk,String refreshToken){
        JWTClaimsSet claims = deviceProofVerifier.verify(compactProof,storedPublicJwk,PROOF_TYPE)
                .orElseThrow(this::invalidProof);

        try {
            if(
                    !"POST".equals(claims.getStringClaim("htm")) ||
                    !refreshProofUri.equals(claims.getStringClaim("htu")) ||
                    !deviceProofVerifier.sha256(refreshToken).equals(claims.getStringClaim("refresh_token_hash"))
            ){
                throw invalidProof();
            }
        } catch (ParseException  exception) {
            throw invalidProof();
        }
        return claims.getJWTID();
    }

    private ApiException invalidProof(){
        return new ApiException(ErrorCode.UNAUTHORIZED,"Invalid device refresh proof");
    }
}
