package com.omcryfio.resource.services;

import com.omcryfio.resource.services.FileVerificationJobService.ClaimedVerificationJob;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.Logger;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

import java.util.Optional;
import java.util.UUID;

@Slf4j
@Service
@ConditionalOnProperty(prefix = "omcryfio.azure", name = "enabled", havingValue = "true")
@RequiredArgsConstructor
public class VerificationJobDispatcher {
    private final FileVerificationJobService  verificationJobService;
    private final VerificationRequestQueue requestQueue;


    public void dispatchDueJobs(int batchSize){
        for(UUID jobId : verificationJobService.findDueJobs(batchSize)){
            dispatchJob(jobId);
        }
    }

    private void dispatchJob(UUID jobId){
        Optional<ClaimedVerificationJob> claimedJob;
        try{
            claimedJob = verificationJobService.claimJob(jobId);
        }catch (RuntimeException exception){
            log.error("Could not dispatch verification job {}. It can be retried after its claim expires.", jobId, exception);
            return;
        }
        if(claimedJob.isEmpty()){
            return;
        }
        try {
            requestQueue.send(claimedJob.get());
        }catch (RuntimeException exception){
            log.warn("Could not send verification job {} to the queue. A retry will be scheduled.",jobId,exception);
            releaseClaim(jobId,claimedJob.get().claimToken());
        }
    }
    private void releaseClaim(UUID jobId,UUID claimToken){
        try{
            verificationJobService.scheduleRetry(jobId,claimToken);
        }catch (RuntimeException exception){
            log.error("Could not schedule a retry for verification job {}. It can be retried after its claim expires.", jobId, exception);
        }
    }
}
