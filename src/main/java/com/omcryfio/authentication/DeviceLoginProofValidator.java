package com.omcryfio.authentication;

import com.nimbusds.jwt.JWTClaimsSet;
import com.omcryfio.common.exception.ApiException;
import com.omcryfio.common.exception.ErrorCode;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.text.ParseException;

@Component
@RequiredArgsConstructor
public class DeviceLoginProofValidator {
    private static final String PROOF_TYPE = "omcryfio-device-login+jwt";
    private final DeviceProofVerifier deviceProofVerifier;

    public void validate(
            String compactProof,
            String validatedPublicJwk,
            String challengeId,
            String clientProof
    ){
        JWTClaimsSet claims = deviceProofVerifier.verify(compactProof,validatedPublicJwk,PROOF_TYPE)
                .orElseThrow(this::invalidProof);
        try{

            if (
                    !challengeId.equals(claims.getStringClaim("challenge_id")) ||
                    !deviceProofVerifier.sha256(clientProof).equals(claims.getStringClaim("srp_proof_hash"))
            ){
                throw invalidProof();
            }

        }catch (ParseException exception){
            throw invalidProof();
        }
    }

    private ApiException invalidProof(){
        return new ApiException(ErrorCode.UNAUTHORIZED,"Invalid device login proof");
    }
}
