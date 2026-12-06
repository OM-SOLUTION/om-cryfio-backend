package com.omcryfio.authentication;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.crypto.ECDSAVerifier;
import com.nimbusds.jose.jwk.ECKey;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import com.omcryfio.common.exception.ApiException;
import com.omcryfio.common.exception.ErrorCode;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.text.ParseException;
import java.time.Instant;
import java.util.Base64;
import java.util.Date;

@Component
public class DeviceLoginProofValidator {
    private static final String PROOF_TYPE = "omcryfio-device-login+jwt";
    public void validate(
            String compactProof,
            String validatedPublicJwk,
            String challengeId,
            String clientProof
    ){
        try{
            SignedJWT proof = SignedJWT.parse(compactProof);
            ECKey publicKey = ECKey.parse(validatedPublicJwk);

            if (
                    !JWSAlgorithm.ES256.equals(proof.getHeader().getAlgorithm()) ||
                    proof.getHeader().getType() == null ||
                    !PROOF_TYPE.equals(proof.getHeader().getType().toString()) ||
                    (proof.getHeader().getCriticalParams() != null &&
                    !proof.getHeader().getCriticalParams().isEmpty()) ||
                    !proof.verify(new ECDSAVerifier(publicKey.toECPublicKey()))
            ){
                throw invalidProof();
            }
            JWTClaimsSet claims = proof.getJWTClaimsSet();
            Date issuedAt = claims.getIssueTime();
            String proofId = claims.getJWTID();
            if(
                    !challengeId.equals(claims.getStringClaim("challenge_id")) ||
                    !sha256(clientProof).equals(claims.getStringClaim("srp_proof_hash")) ||
                    issuedAt == null ||
                    proofId == null ||
                    !proofId.matches("^[A-Za-z0-9_-]{22,128}$")
            ){
                throw invalidProof();
            }
            Instant now = Instant.now();
            Instant createdAt = issuedAt.toInstant();

            if(
                    createdAt.isBefore(now.minusSeconds(60)) ||
                    createdAt.isAfter(now.plusSeconds(30))
            ){
                throw invalidProof();
            }

        }catch (ParseException | JOSEException | IllegalArgumentException exception){
            throw invalidProof();
        }
    }
    private String sha256(String value){
        try{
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
        return new ApiException(ErrorCode.UNAUTHORIZED,"Invalid device login proof");
    }
}
