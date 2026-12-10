package com.omcryfio.authentication.session;

import com.omcryfio.account.repository.DeviceRefreshProofRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;

@Slf4j
@Service
@RequiredArgsConstructor
public class DeviceRefreshProofCleanupService {
    private final DeviceRefreshProofRepository deviceRefreshProofRepository;

    @Scheduled(
            initialDelayString = "${omcryfio.device-proof-cleanup.initial-delay-ms:60000}",
            fixedDelayString = "${omcryfio.device-proof-cleanup.fixed-delay-ms:60000}"
    )
    @Transactional
    public void deleteExpiredProofs() {
        int deleted = deviceRefreshProofRepository.deleteExpired(Instant.now());
        if (deleted > 0) {
            log.info("Deleted {} expired device refresh proof records", deleted);
        }
    }
}
