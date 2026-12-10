package com.omcryfio.verifier;

import com.azure.storage.blob.BlobClient;
import com.azure.storage.blob.BlobContainerClient;
import com.azure.storage.blob.models.BlobRequestConditions;
import com.azure.storage.blob.options.BlobInputStreamOptions;

import java.io.IOException;
import java.io.InputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Base64;
import java.util.Objects;

public final class BlobSha256Verifier {
    private final BlobContainerClient containerClient;

    public BlobSha256Verifier(BlobContainerClient containerClient) {
        this.containerClient = Objects.requireNonNull(containerClient, "Container client is required");
    }

    public VerificationHash calculate(
            String blobName,
            String expectedETag,
            long expectedSizeBytes
    ) throws IOException {
        if (blobName == null || blobName.isBlank()) {
            throw new IllegalArgumentException("Blob name is required");
        }

        if (expectedETag == null || expectedETag.isBlank()) {
            throw new IllegalArgumentException("Expected ETag is required");
        }

        if (expectedSizeBytes <= 0) {
            throw new IllegalArgumentException("Expected size must be greater than zero");
        }

        BlobClient blobClient = containerClient.getBlobClient(blobName);

        BlobRequestConditions conditions = new BlobRequestConditions().setIfMatch(expectedETag);
        
        BlobInputStreamOptions options = new BlobInputStreamOptions().setRequestConditions(conditions);

        MessageDigest digest = newSha256();
        long totalBytes = 0;

        try (InputStream input = blobClient.openInputStream(options)) {
            byte[] buffer = new byte[64 * 1024];
            int bytesRead;

            while ((bytesRead = input.read(buffer)) != -1) {
                totalBytes = Math.addExact(totalBytes, bytesRead);

                if (totalBytes > expectedSizeBytes) {
                    throw new IllegalStateException("Blob is larger than the expected size");
                }

                digest.update(buffer, 0, bytesRead);
            }
        }

        if (totalBytes != expectedSizeBytes) {
            throw new IllegalStateException("Blob size does not match the expected size");
        }

        return new VerificationHash(
                expectedETag,
                totalBytes,
                Base64.getEncoder().encodeToString(digest.digest())
        );
    }


    private MessageDigest newSha256() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is unavailable", exception);
        }
    }

    public record VerificationHash(
            String verifiedETag,
            long sizeBytes,
            String sha256Base64
    ) {
    }
}
