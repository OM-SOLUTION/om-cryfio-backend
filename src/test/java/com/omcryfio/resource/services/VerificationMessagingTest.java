package com.omcryfio.resource.services;

import com.azure.core.http.rest.PagedIterable;
import com.azure.core.util.BinaryData;
import com.azure.storage.queue.QueueClient;
import com.azure.storage.queue.models.QueueMessageItem;
import com.omcryfio.common.exception.InvalidVerificationMessageException;
import com.omcryfio.resource.services.FileVerificationJobService.ClaimedVerificationJob;
import com.omcryfio.resource.services.FileVerificationJobService.VerificationResult;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.BeanUtils;

import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static com.omcryfio.resource.services.UploadFixtures.SHA256;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** Dispatcher, request queue, result queue and result processor. */
class VerificationMessagingTest {

    private final FileVerificationJobService jobs = mock(FileVerificationJobService.class);
    private final VerificationResultProcessor processor = new VerificationResultProcessor(jobs);
    private final UUID jobId = UUID.randomUUID();
    private final UUID claim = UUID.randomUUID();

    // --- dispatcher

    @Test
    void sendsEachClaimedJob() {
        VerificationRequestQueue queue = mock(VerificationRequestQueue.class);
        ClaimedVerificationJob claimed = claimed();
        when(jobs.findDueJobs(50)).thenReturn(List.of(jobId, UUID.randomUUID()));
        when(jobs.claimJob(jobId)).thenReturn(Optional.of(claimed));

        new VerificationJobDispatcher(jobs, queue).dispatchDueJobs(50);

        verify(queue).send(claimed);
    }

    @Test
    void aFailedSendReleasesTheClaimForARetry() {
        VerificationRequestQueue queue = mock(VerificationRequestQueue.class);
        when(jobs.findDueJobs(50)).thenReturn(List.of(jobId));
        when(jobs.claimJob(jobId)).thenReturn(Optional.of(claimed()));
        doThrow(new IllegalStateException("queue down")).when(queue).send(any());

        new VerificationJobDispatcher(jobs, queue).dispatchDueJobs(50);

        verify(jobs).scheduleRetry(jobId, claim);
    }

    @Test
    void oneFailedClaimDoesNotStopTheBatch() {
        VerificationRequestQueue queue = mock(VerificationRequestQueue.class);
        UUID broken = UUID.randomUUID();
        when(jobs.findDueJobs(50)).thenReturn(List.of(broken, jobId));
        when(jobs.claimJob(broken)).thenThrow(new IllegalStateException("locked"));
        when(jobs.claimJob(jobId)).thenReturn(Optional.of(claimed()));

        new VerificationJobDispatcher(jobs, queue).dispatchDueJobs(50);

        verify(queue).send(any());
    }

    @Test
    void theRequestMessageCarriesWhatTheVerifierNeeds() throws Exception {
        QueueClient client = mock(QueueClient.class);
        var constructor = VerificationRequestQueue.class.getDeclaredConstructor(QueueClient.class);

        BeanUtils.instantiateClass(constructor, client).send(claimed());

        ArgumentCaptor<String> message = ArgumentCaptor.forClass(String.class);
        verify(client).sendMessage(message.capture());
        assertThat(message.getValue()).contains(jobId.toString(), claim.toString(),
                "\"blobName\":\"objects/blob\"", "\"expectedETag\":\"etag\"", "\"expectedSizeBytes\":20");
    }

    // --- result processor

    @Test
    void appliesAVerifiedResult() {
        processor.process(verified(Base64.getEncoder().encodeToString(SHA256), "etag", 20));

        verify(jobs).applyResult(jobId, claim, "etag", 20, SHA256);
    }

    @ParameterizedTest
    @ValueSource(strings = {"BLOB_UNAVAILABLE", "VERIFICATION_FAILED"})
    void appliesAFailureResult(String outcome) {
        processor.process(message(outcome));

        verify(jobs).applyUnavailableResult(jobId, claim);
    }

    @Test
    void rejectsIncompleteOrMalformedResults() {
        String hash = Base64.getEncoder().encodeToString(SHA256);
        List<String> invalid = List.of(
                "not json",
                "null",
                "{}",
                message("SOMETHING_ELSE"),
                message("VERIFIED"),
                verified(hash, " ", 20),
                verified(hash, "etag", 0),
                verified("!!!", "etag", 20),
                verified("AQID", "etag", 20));

        for (String value : invalid) {
            assertThatThrownBy(() -> processor.process(value))
                    .as(value)
                    .isInstanceOf(InvalidVerificationMessageException.class);
        }
        verifyNoInteractions(jobs);
    }

    // --- result queue

    @Test
    void aProcessedResultIsDeleted() {
        QueueClient results = mock(QueueClient.class);
        QueueClient poison = mock(QueueClient.class);
        receive(results, item(message("BLOB_UNAVAILABLE"), 1));
        when(jobs.applyUnavailableResult(jobId, claim)).thenReturn(VerificationResult.STALE_CLAIM);

        new VerificationResultQueue(results, poison, processor).processAvailableResults();

        verify(results).deleteMessage("message-id", "receipt");
        verifyNoInteractions(poison);
    }

    @Test
    void anInvalidMessageIsLeftForARetry() {
        QueueClient results = mock(QueueClient.class);
        QueueClient poison = mock(QueueClient.class);
        receive(results, item("garbage", 4));

        new VerificationResultQueue(results, poison, processor).processAvailableResults();

        verify(results, never()).deleteMessage(anyString(), anyString());
        verifyNoInteractions(poison);
    }

    @Test
    void afterFiveTriesAnInvalidMessageMovesToThePoisonQueue() {
        QueueClient results = mock(QueueClient.class);
        QueueClient poison = mock(QueueClient.class);
        receive(results, item("garbage", 5));

        new VerificationResultQueue(results, poison, processor).processAvailableResults();

        verify(poison).sendMessage("garbage");
        verify(results).deleteMessage("message-id", "receipt");
    }

    private ClaimedVerificationJob claimed() {
        return new ClaimedVerificationJob(jobId, UUID.randomUUID(), "objects/blob", "etag", 20, claim,
                Instant.now().plusSeconds(60));
    }

    private String message(String outcome) {
        return "{\"jobId\":\"%s\",\"claimToken\":\"%s\",\"outcome\":\"%s\"}".formatted(jobId, claim, outcome);
    }

    private String verified(String hash, String etag, long size) {
        return ("{\"jobId\":\"%s\",\"claimToken\":\"%s\",\"outcome\":\"VERIFIED\","
                + "\"verifiedETag\":\"%s\",\"sizeBytes\":%d,\"sha256Base64\":\"%s\"}")
                .formatted(jobId, claim, etag, size, hash);
    }

    private static QueueMessageItem item(String body, long dequeueCount) {
        QueueMessageItem item = mock(QueueMessageItem.class);
        when(item.getBody()).thenReturn(BinaryData.fromString(body));
        when(item.getDequeueCount()).thenReturn(dequeueCount);
        when(item.getMessageId()).thenReturn("message-id");
        when(item.getPopReceipt()).thenReturn("receipt");
        return item;
    }

    @SuppressWarnings("unchecked")
    private static void receive(QueueClient client, QueueMessageItem item) {
        PagedIterable<QueueMessageItem> page = mock(PagedIterable.class);
        when(page.iterator()).thenReturn(List.of(item).iterator());
        when(client.receiveMessages(32)).thenReturn(page);
    }
}
