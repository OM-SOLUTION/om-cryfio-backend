package com.omcryfio.authentication.session;

import com.omcryfio.account.repository.AccountSessionRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;

@Slf4j
@Service
@RequiredArgsConstructor
public class AccountSessionCleanupService {
    private static final Duration RETENTION = Duration.ofDays(30);
    private final AccountSessionRepository accountSessionRepository;
    @Scheduled(
            initialDelayString = "${omcryfio.session-cleanup.initial-delay-ms:3600000}",
            fixedDelayString = "${omcryfio.session-cleanup.fixed-delay-ms:86400000}"
    )
    @Transactional
    public void deleteEndedSessions(){
        int deleted = accountSessionRepository.deleteEndedBefore(Instant.now().minus(RETENTION));
        if(deleted > 0){
            log.info("Deleted {} ended sessions", deleted);
        }
    }
}
