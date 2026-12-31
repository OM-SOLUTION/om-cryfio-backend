package com.omcryfio.notification.services;

import com.omcryfio.common.exception.ApiException;
import com.omcryfio.common.exception.ErrorCode;
import com.omcryfio.notification.domain.UserNotification;
import com.omcryfio.notification.dto.InboxResponse;
import com.omcryfio.notification.dto.NotificationResponse;
import com.omcryfio.notification.repository.UserNotificationRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Slice;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class NotificationService {
    private static final int MAX_PAGE_SIZE = 100;
    private final UserNotificationRepository notificationRepository;

    @Transactional(readOnly = true)
    public InboxResponse list(UUID accountId, int page, int size) {
        if (page < 0 || size < 1 || size > MAX_PAGE_SIZE) {
            throw new ApiException(ErrorCode.VALIDATION_ERROR, "Page must be 0 or greater and size must be between 1 and 100");
        }
        Slice<UserNotification> notifications = notificationRepository.findAllByAccount_IdOrderByCreatedAtDescIdDesc(
                accountId,
                PageRequest.of(page, size)
        );

        List<NotificationResponse> items = notifications.getContent()
                .stream()
                .map(NotificationResponse::from)
                .toList();

        return new InboxResponse(
                items,
                notifications.getNumber(),
                notifications.getSize(),
                notifications.hasNext(),
                notificationRepository.countByAccount_IdAndReadAtIsNull(accountId)
        );
    }

    @Transactional
    public void markAsRead(UUID accountId, UUID notificationId) {
        int updated = notificationRepository.markAsRead(
                notificationId,
                accountId,
                Instant.now()
        );
        if (
                updated == 0 &&
                        !notificationRepository.existsByIdAndAccount_Id(notificationId, accountId)
        ) {
            throw new ApiException(ErrorCode.RESOURCE_NOT_FOUND, "Notification not found");
        }
    }


    @Transactional
    public int markAllRead(UUID accountId) {
        return notificationRepository.markAllAsRead(accountId, Instant.now());
    }

}
