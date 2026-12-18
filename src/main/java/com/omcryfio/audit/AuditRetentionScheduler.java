package com.omcryfio.audit;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@RequiredArgsConstructor
public class AuditRetentionScheduler {
    private final AuditService auditService;

    @Scheduled(cron = "0 30 3 * * *", zone = "UTC")
    public void purgeExpired() {
        try {
            log.info("Audit retention: deleted {} events", auditService.purgeExpired());
        } catch (RuntimeException exception) {
            log.error("Audit retention failed", exception);
        }
    }
}
