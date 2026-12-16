package com.omcryfio.verifier;

import com.azure.identity.DefaultAzureCredentialBuilder;
import com.azure.storage.blob.BlobContainerClient;
import com.azure.storage.blob.BlobServiceClientBuilder;
import com.azure.storage.blob.models.BlobStorageException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.microsoft.azure.functions.OutputBinding;
import com.microsoft.azure.functions.annotation.BindingName;
import com.microsoft.azure.functions.annotation.FunctionName;
import com.microsoft.azure.functions.annotation.QueueOutput;
import com.microsoft.azure.functions.annotation.QueueTrigger;

import java.io.IOException;
import java.util.UUID;

public class VerifyBlobFunction {
    private static final long MAX_DEQUEUE_COUNT = 3;
    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();
    private static final BlobContainerClient CONTAINER_CLIENT = new BlobServiceClientBuilder()
            .endpoint(requiredEnvironmentVariable("AZURE_BLOB_ENDPOINT"))
            .credential(new DefaultAzureCredentialBuilder().build())
            .buildClient()
            .getBlobContainerClient(requiredEnvironmentVariable("AZURE_BLOB_CONTAINER"));

    @FunctionName("verifyBlob")
    public void verifyBlob(
            @QueueTrigger(
                    name = "request",
                    queueName = "verification-requests",
                    connection = "VerifierQueue"
            ) String requestJson,
            @QueueOutput(
                    name = "result",
                    queueName = "verification-results",
                    connection = "VerifierQueue"
            ) OutputBinding<String> resultOutput,
            @BindingName("DequeueCount") long dequeueCount
    ) throws Exception {
        VerificationRequest request = OBJECT_MAPPER.readValue(requestJson, VerificationRequest.class);
        validateRequest(request);


        BlobSha256Verifier verifier = new BlobSha256Verifier(CONTAINER_CLIENT);
        VerificationResult result;
        try {
            BlobSha256Verifier.VerificationHash hash = verifier.calculate(
                    request.blobName(),
                    request.expectedETag(),
                    request.expectedSizeBytes()
            );
            result = new VerificationResult(
                    request.jobId(),
                    request.claimToken(),
                    "VERIFIED",
                    hash.verifiedETag(),
                    hash.sizeBytes(),
                    hash.sha256Base64()
            );
        } catch (BlobStorageException exception) {
            int statusCode = exception.getStatusCode();
            if (statusCode == 404 || statusCode == 412) {
                result = new VerificationResult(
                        request.jobId(),
                        request.claimToken(),
                        "BLOB_UNAVAILABLE",
                        null,
                        0,
                        null
                );
            } else if (dequeueCount < MAX_DEQUEUE_COUNT) {
                throw exception;
            } else {
                result = new VerificationResult(
                        request.jobId(),
                        request.claimToken(),
                        "VERIFICATION_FAILED",
                        null,
                        0,
                        null
                );
            }
        } catch (IOException | RuntimeException exception) {
            if (dequeueCount < MAX_DEQUEUE_COUNT) {
                throw exception;
            }
            result = new VerificationResult(
                    request.jobId(),
                    request.claimToken(),
                    "VERIFICATION_FAILED",
                    null,
                    0,
                    null);
        }
        resultOutput.setValue(OBJECT_MAPPER.writeValueAsString(result));
    }

    private static void validateRequest(VerificationRequest request) {
        if (
                request == null ||
                        request.jobId() == null ||
                        request.claimToken() == null ||
                        request.blobName() == null ||
                        !request.blobName().startsWith("objects/") ||
                        request.expectedETag() == null ||
                        request.expectedETag().isBlank() ||
                        request.expectedSizeBytes() <= 0


        ) {
            throw new IllegalStateException("Invalid verification request");
        }
    }

    private static String requiredEnvironmentVariable(String name) {
        String value = System.getenv(name);
        if (value == null || value.isBlank()) {
            throw new IllegalStateException("Missing environment variable: " + name);
        }
        return value;
    }

    public record VerificationRequest(
            UUID jobId,
            UUID claimToken,
            String blobName,
            String expectedETag,
            long expectedSizeBytes
    ) {
    }

    public record VerificationResult(
            UUID jobId,
            UUID claimToken,
            String outcome,
            String verifiedETag,
            long sizeBytes,
            String sha256Base64
    ) {
    }
}
