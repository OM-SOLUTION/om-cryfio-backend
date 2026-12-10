package com.omcryfio.authentication;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.crypto.ECDSAVerifier;
import com.nimbusds.jose.jwk.ECKey;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.text.ParseException;
import java.time.Instant;
import java.util.Base64;
import java.util.Date;
import java.util.Optional;

@Component
public class DeviceProofVerifier {
    private static final String PROOF_ID_PATTERN = "^[A-Za-z0-9_-]{22,128}$";
    private static final long MAX_PROOF_AGE_SECONDS = 60;
    private static final long MAX_CLOCK_SKEW_SECONDS = 30;

    public Optional<JWTClaimsSet> verify(String compactProof, String publicJwk, String proofType) {
        if (compactProof == null || publicJwk == null || publicJwk.isBlank()) {
            return Optional.empty();
        }
        try {
            SignedJWT proof = SignedJWT.parse(compactProof);
            ECKey publicKey = ECKey.parse(publicJwk);

            if (
                    !JWSAlgorithm.ES256.equals(proof.getHeader().getAlgorithm()) ||
                            proof.getHeader().getType() == null ||
                            !proofType.equals(proof.getHeader().getType().toString()) ||
                            (proof.getHeader().getCriticalParams() != null &&
                                    !proof.getHeader().getCriticalParams().isEmpty()) ||
                            !proof.verify(new ECDSAVerifier(publicKey.toECPublicKey()))
            ) {
                return Optional.empty();
            }

            JWTClaimsSet claims = proof.getJWTClaimsSet();
            Date issuedAt = claims.getIssueTime();
            String proofId = claims.getJWTID();

            if (issuedAt == null || proofId == null || !proofId.matches(PROOF_ID_PATTERN)) {
                return Optional.empty();
            }

            Instant now = Instant.now();
            Instant createdAt = issuedAt.toInstant();

            if (
                    createdAt.isBefore(now.minusSeconds(MAX_PROOF_AGE_SECONDS)) ||
                            createdAt.isAfter(now.plusSeconds(MAX_CLOCK_SKEW_SECONDS))
            ) {
                return Optional.empty();
            }
            return Optional.of(claims);
        } catch (ParseException | JOSEException | IllegalArgumentException exception) {
            return Optional.empty();
        }
    }

    public String sha256(String value) {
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
}