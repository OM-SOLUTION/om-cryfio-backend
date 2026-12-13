package com.omcryfio.resource.services;

import com.azure.storage.queue.QueueClient;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.omcryfio.resource.services.FileVerificationJobService.ClaimedVerificationJob;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

import java.util.UUID;


@Service
@ConditionalOnProperty(prefix = "omcryfio.azure", name = "enabled", havingValue = "true")
public class VerificationRequestQueue {
    private final QueueClient verificationRequestsQueueClient;
    private final ObjectMapper objectMapper = new ObjectMapper();

    private VerificationRequestQueue(
            @Qualifier("verificationRequestsQueueClient")
            QueueClient verificationRequestsQueueClient
    ) {
        this.verificationRequestsQueueClient = verificationRequestsQueueClient;
    }

    public void send(ClaimedVerificationJob job) {
        VerificationRequest request = new VerificationRequest(
                job.jobId(),
                job.claimToken(),
                job.blobName(),
                job.expectedETag(),
                job.expectedSizeBytes()
        );
        try {
            String message = objectMapper.writeValueAsString(request);
            verificationRequestsQueueClient.sendMessage(message);
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("Could not serialize verification request", exception);
        }
    }

    public record VerificationRequest(
            UUID jobId,
            UUID claimToken,
            String blobName,
            String expectedETag,
            long expectedSizeBytes
    ) {
    }
}
