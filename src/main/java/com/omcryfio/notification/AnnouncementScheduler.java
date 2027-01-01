package com.omcryfio.notification;

import com.omcryfio.notification.services.AnnouncementProcessor;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "omcryfio.notifications.scheduler-enabled", havingValue = "true", matchIfMissing = true)
public class AnnouncementScheduler {
    private static final int MAX_ANNOUNCEMENTS_PER_RUN = 10;
    private final AnnouncementProcessor announcementProcessor;

    @Scheduled(
            initialDelayString = "${omcryfio.notifications.initial-delay-ms:10000}",
            fixedDelayString = "${omcryfio.notifications.poll-delay-ms:5000}"
    )
    public void processAnnouncements() {
        try {
            for (int i = 0; i < MAX_ANNOUNCEMENTS_PER_RUN; i++) {
                if (!announcementProcessor.processNext()) {
                    return;
                }
            }
        } catch (RuntimeException exception) {
            log.error("Announcement processing failed; it will be retried", exception);
        }
    }
}
