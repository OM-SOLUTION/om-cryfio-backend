package com.omcryfio.resource;

import com.omcryfio.maintenance.MaintenanceService;
import com.omcryfio.resource.services.RecycleBinPurgeBatchService;
import com.omcryfio.resource.services.UploadCleanupBatchService;
import com.omcryfio.resource.services.VerificationJobDispatcher;
import com.omcryfio.resource.services.VerificationResultQueue;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class SchedulersTest {

    private final UploadCleanupBatchService cleanup = mock(UploadCleanupBatchService.class);
    private final MaintenanceService maintenance = mock(MaintenanceService.class);

    @Test
    void uploadCleanupRunsWhenNotPaused() {
        when(cleanup.runOnce(100)).thenReturn(result(0, 0));

        new UploadCleanupScheduler(cleanup, maintenance).runCleanup();

        verify(cleanup).runOnce(100);
    }

    @Test
    void uploadCleanupWaitsWhilePaused() {
        when(maintenance.shouldPauseUploadCleanup()).thenReturn(true);

        new UploadCleanupScheduler(cleanup, maintenance).runCleanup();

        verifyNoInteractions(cleanup);
    }

    @Test
    void aFailingBatchNeverEscapesAScheduler() {
        RecycleBinPurgeBatchService purge = mock(RecycleBinPurgeBatchService.class);
        VerificationJobDispatcher dispatcher = mock(VerificationJobDispatcher.class);
        VerificationResultQueue results = mock(VerificationResultQueue.class);
        when(cleanup.runOnce(100)).thenThrow(new IllegalStateException("down"));
        when(purge.runOnce(100)).thenThrow(new IllegalStateException("down"));
        org.mockito.Mockito.doThrow(new IllegalStateException("down")).when(dispatcher).dispatchDueJobs(50);
        org.mockito.Mockito.doThrow(new IllegalStateException("down")).when(results).processAvailableResults();
        VerificationScheduler verification = new VerificationScheduler(dispatcher, results);

        assertThatCode(() -> {
            new UploadCleanupScheduler(cleanup, maintenance).runCleanup();
            new RecycleBinPurgeScheduler(purge).runPurge();
            verification.dispatchJobs();
            verification.processResults();
        }).doesNotThrowAnyException();
    }

    @Test
    void theOneOffJobSucceedsWhenNothingFailed() {
        when(cleanup.runOnce(100)).thenReturn(result(0, 0));

        assertThatCode(() -> new UploadCleanupJobRunner(cleanup).run(null)).doesNotThrowAnyException();
    }

    @ParameterizedTest
    @CsvSource({"1, 0", "0, 1"})
    void theOneOffJobFailsWhenSomethingWasNotCleaned(int retryRequired, int errors) {
        when(cleanup.runOnce(100)).thenReturn(result(retryRequired, errors));

        assertThatThrownBy(() -> new UploadCleanupJobRunner(cleanup).run(null))
                .isInstanceOf(IllegalStateException.class);
    }

    private static UploadCleanupBatchService.CleanupBatchResult result(int retryRequired, int errors) {
        return new UploadCleanupBatchService.CleanupBatchResult(0, 0, 0, retryRequired, errors);
    }
}
