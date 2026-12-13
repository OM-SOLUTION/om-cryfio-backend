package com.omcryfio.resource;

import com.omcryfio.resource.services.VerificationJobDispatcher;
import com.omcryfio.resource.services.VerificationResultQueue;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Profile;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@Profile("dev")
@RequiredArgsConstructor
@ConditionalOnProperty(name = "omcryfio.verification.scheduler-enabled", havingValue = "true" )
public class VerificationScheduler {
    private final VerificationJobDispatcher dispatcher;
    private final VerificationResultQueue resultQueue;

    @Scheduled(
            initialDelayString = "${omcryfio.verification.initial-delay-ms:10000}",
            fixedDelayString = "${omcryfio.verification.dispatch-delay-ms:5000}"
    )
    public void dispatchJobs(){
        try{
            dispatcher.dispatchDueJobs(50);
        } catch (RuntimeException exception) {
            log.error("Verification dispatch batch failed",exception);
        }
    }

    @Scheduled(
            initialDelayString = "${omcryfio.verification.initial-delay-ms:10000}",
            fixedDelayString = "${omcryfio.verification.dispatch-delay-ms:5000}"
    )
    public void processResults(){
        try{
            resultQueue.processAvailableResults();
        }catch (RuntimeException exception){
            log.error("Verification result batch failed",exception);
        }
    }
}
