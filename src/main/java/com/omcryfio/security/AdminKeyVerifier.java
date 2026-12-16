package com.omcryfio.security;


import com.omcryfio.common.exception.ApiException;
import com.omcryfio.common.exception.ErrorCode;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;

@Slf4j
@Component

public class AdminKeyVerifier {
    private static final int MIN_KEY_LENGTH = 32;
    private final byte[] expectedKeyHash;

    public AdminKeyVerifier(@Value("${omcryfio.admin.api-key:}") String apiKey) {
        if (apiKey == null || apiKey.length() < MIN_KEY_LENGTH) {
            log.warn("Admin API key is missing or too short; admin endpoints are disabled");
            this.expectedKeyHash = null;
            return;
        }
        this.expectedKeyHash = sha256(apiKey);
    }

    public void verify(String providedKey) {
        if (
            expectedKeyHash == null ||
            providedKey == null ||
            !MessageDigest.isEqual(expectedKeyHash, sha256(providedKey))
        ) {
            log.warn("Rejected admin request with an invalid key");
            throw new ApiException(ErrorCode.FORBIDDEN, "Access denied");
        }
    }

    private static byte[] sha256(String value) {
        try {
            return MessageDigest.getInstance("SHA-256")
                    .digest(value.getBytes(StandardCharsets.UTF_8));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 must be available in the Java runtime", exception);
        }
    }
}
