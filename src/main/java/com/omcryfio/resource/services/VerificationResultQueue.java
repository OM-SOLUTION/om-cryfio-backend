package com.omcryfio.resource.services;

import com.azure.storage.queue.QueueClient;
import com.azure.storage.queue.models.QueueMessageItem;
import com.omcryfio.common.exception.InvalidVerificationMessageException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;
import com.omcryfio.resource.services.FileVerificationJobService.VerificationResult;

@Slf4j
@Service
@ConditionalOnProperty(prefix = "omcryfio.azure", name = "enabled", havingValue = "true")
public class VerificationResultQueue {
    private static final long MAX_INVALID_MESSAGE_RECEIVES = 5;
    private static final int MAX_MESSAGES_PER_BATCH = 32;

    private final QueueClient verificationResultsQueueClient;
    private final QueueClient verificationResultsPoisonQueueClient;
    private final VerificationResultProcessor resultProcessor;

    public VerificationResultQueue(
            @Qualifier("verificationResultsQueueClient")
            QueueClient verificationResultsQueueClient,
            @Qualifier("verificationResultsPoisonQueueClient")
            QueueClient verificationResultsPoisonQueueClient,
            VerificationResultProcessor resultProcessor
    ) {
        this.verificationResultsQueueClient = verificationResultsQueueClient;
        this.verificationResultsPoisonQueueClient = verificationResultsPoisonQueueClient;
        this.resultProcessor = resultProcessor;
    }

    public void processAvailableResults() {
        for (QueueMessageItem message : verificationResultsQueueClient.receiveMessages(MAX_MESSAGES_PER_BATCH)) {
            processMessage(message);
        }
    }

    private void processMessage(QueueMessageItem message) {
        VerificationResult result;
        try {
            result = resultProcessor.process(message.getBody().toString());
        } catch (InvalidVerificationMessageException exception) {
            handleInvalidMessage(message, exception);
            return;
        }
        // NOTE : Handle every verification outcome explicitly before deciding whether to delete the message.
        //  A switch expression without a default forces new enum values to be handled.
        boolean shouldDelete = switch (result) {
            case VERIFIED,
                 INTEGRITY_MISMATCH,
                 BLOB_UNAVAILABLE,
                 STALE_CLAIM,
                 FILE_NOT_VERIFYING,
                 FILE_NOT_FOUND,
                 JOB_NOT_FOUND -> true;
        };
        if (shouldDelete) {
            deleteResultMessage(message);
        }

    }

    private void handleInvalidMessage(QueueMessageItem message, InvalidVerificationMessageException exception) {
        if (message.getDequeueCount() < MAX_INVALID_MESSAGE_RECEIVES) {
            log.warn(
                    "Invalid verification result message {}. It will be retried.",
                    message.getMessageId(),
                    exception
            );
            return;
        }
        verificationResultsPoisonQueueClient.sendMessage(message.getBody().toString());
        deleteResultMessage(message);

        log.error(
                "Invalid verification result message {} moved to the poison queue.",
                message.getMessageId()
        );
    }

    private void deleteResultMessage(QueueMessageItem message) {
        verificationResultsQueueClient.deleteMessage(
                message.getMessageId(),
                message.getPopReceipt()
        );
    }
}
