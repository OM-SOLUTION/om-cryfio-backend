package com.omcryfio.authentication.session;


import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.crypto.ECDSAVerifier;
import com.nimbusds.jose.jwk.ECKey;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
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

    public DeviceRefreshProofValidator(@Value("${omcryfio.auth.refresh-proof-uri}") String refreshProofUri){
        this.refreshProofUri = refreshProofUri;
    }

    public String validate(String compactProof,String storedPublicJwk,String refreshToken){
        if(storedPublicJwk == null || storedPublicJwk.isBlank()){
            throw invalidProof();
        }
        try {
            SignedJWT proof = SignedJWT.parse(compactProof);
            ECKey publicKey = ECKey.parse(storedPublicJwk);

            if (
                    !JWSAlgorithm.ES256.equals(proof.getHeader().getAlgorithm()) ||
                    proof.getHeader().getType() == null ||
                    !PROOF_TYPE.equals(proof.getHeader().getType().toString()) ||
                    (
                            proof.getHeader().getCriticalParams() != null
                            &&
                            !proof.getHeader().getCriticalParams().isEmpty()
                    ) ||
                    !proof.verify(new ECDSAVerifier(publicKey.toECPublicKey()))
            ) {
                throw invalidProof();
            }

            JWTClaimsSet claims = proof.getJWTClaimsSet();
            Date issuedAt = claims.getIssueTime();
            String proofId = claims.getJWTID();

            if (
                    !"POST".equals(claims.getStringClaim("htm")) ||
                    !refreshProofUri.equals(claims.getStringClaim("htu")) ||
                    !sha256(refreshToken).equals(claims.getStringClaim("refresh_token_hash")) ||
                    issuedAt == null ||
                    proofId == null ||
                    !proofId.matches("^[A-Za-z0-9_-]{22,128}$")
            ) {
                throw invalidProof();
            }

            Instant now = Instant.now();
            Instant createdAt = issuedAt.toInstant();

            if (createdAt.isBefore(now.minusSeconds(60)) || createdAt.isAfter(now.plusSeconds(30))) {
                throw invalidProof();
            }

            return proofId;

        } catch (ParseException | JOSEException | IllegalArgumentException exception) {
            throw invalidProof();
        }
    }


    private String sha256(String value){
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(value.getBytes(StandardCharsets.US_ASCII));

            return Base64.getUrlEncoder()
                    .withoutPadding()
                    .encodeToString(digest);
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is unavailable", exception);
        }
    }
    private ApiException invalidProof(){
        return new ApiException(ErrorCode.UNAUTHORIZED,"Invalid device refresh proof");
    }
}
