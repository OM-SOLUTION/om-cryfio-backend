package com.omcryfio.resource.services;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.omcryfio.common.exception.InvalidVerificationMessageException;
import com.omcryfio.resource.services.FileVerificationJobService.VerificationResult;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

import java.util.Base64;
import java.util.UUID;

@Service
@ConditionalOnProperty(prefix = "omcryfio.azure", name = "enabled", havingValue = "true")
public class VerificationResultProcessor {
    private final FileVerificationJobService verificationJobService;
    private final ObjectMapper objectMapper = new ObjectMapper();

    public VerificationResultProcessor(FileVerificationJobService verificationJobService) {
        this.verificationJobService = verificationJobService;
    }

    public VerificationResult process(String message) {
        VerifierResult result;
        try {
            result = objectMapper.readValue(message, VerifierResult.class);
        } catch (JsonProcessingException exception) {
            throw new InvalidVerificationMessageException("Invalid verification result message", exception);
        }
        if (
                result == null ||
                        result.jobId() == null ||
                        result.claimToken() == null ||
                        result.outcome() == null ||
                        result.outcome.isBlank()
        ) {
            throw new InvalidVerificationMessageException("Verification result is missing required values");
        }

        if ("BLOB_UNAVAILABLE".equals(result.outcome()) || "VERIFICATION_FAILED".equals(result.outcome())) {
            return verificationJobService.applyUnavailableResult(result.jobId(), result.claimToken());
        }
        if (!"VERIFIED".equals(result.outcome())) {
            throw new InvalidVerificationMessageException("Unknown verification result outcome");
        }
        if (
                result.verifiedETag() == null ||
                        result.verifiedETag.isBlank() ||
                        result.sizeBytes <= 0 ||
                        result.sha256Base64() == null
        ){
            throw new InvalidVerificationMessageException("Verified result is missing required values");
        }
        byte[] calculatedSha256;
        try {
            calculatedSha256 = Base64.getDecoder().decode(result.sha256Base64);
        } catch (IllegalArgumentException exception) {
            throw new InvalidVerificationMessageException("Verification result contains an invalid SHA-256", exception);
        }
        if (calculatedSha256.length != 32) {
            throw new InvalidVerificationMessageException("Verification result must contain a 32-byte SHA-256");
        }
        return verificationJobService.applyResult(
                result.jobId(),
                result.claimToken(),
                result.verifiedETag(),
                result.sizeBytes(),
                calculatedSha256
        );
    }

    public record VerifierResult(
            UUID jobId,
            UUID claimToken,
            String outcome,
            String verifiedETag,
            long sizeBytes,
            String sha256Base64
    ) {
    }

}
