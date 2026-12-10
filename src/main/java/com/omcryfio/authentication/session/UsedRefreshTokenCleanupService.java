package com.omcryfio.authentication.session;

import com.omcryfio.account.domain.UsedRefreshToken;
import com.omcryfio.account.repository.UsedRefreshTokenRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;

@Slf4j
@Service
@RequiredArgsConstructor
public class UsedRefreshTokenCleanupService {
    private final UsedRefreshTokenRepository usedRefreshTokenRepository;
    @Scheduled(
            initialDelayString = "${omcryfio.token-cleanup.initial-delay-ms:3600000}",
            fixedDelayString = "${omcryfio.token-cleanup.fixed-delay-ms:3600000}"
    )
    @Transactional
    public void deleteExpiredHistory(){
        int deleted = usedRefreshTokenRepository.deleteForExpiredSessions(Instant.now());
        if(deleted > 0){
            log.info("Deleted {} expired refresh-token history records", deleted);
        }
    }

}
