package com.omcryfio.notification.services;

import com.omcryfio.notification.domain.NotificationAnnouncement;
import com.omcryfio.notification.repository.NotificationAnnouncementRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class AnnouncementProcessor {
    private final NotificationAnnouncementRepository announcementRepository;

    @Transactional
    public boolean processNext() {
        NotificationAnnouncement announcement = announcementRepository.lockNextPendingInApp()
                .orElse(null);

        if (announcement == null) {
            return false;
        }
        announcementRepository.createInboxItems(announcement.getId());
        int updated = announcementRepository.markCompleted(announcement.getId());
        if (updated != 1) {
            throw new IllegalStateException("Announcement could not be marked as completed");
        }
        return true;
    }
}
