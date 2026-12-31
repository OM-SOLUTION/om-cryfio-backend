package com.omcryfio.notification.domain;

import com.omcryfio.account.domain.Account;
import com.omcryfio.notification.domain.enums.NotificationType;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

@Getter
@Entity
@Table(name = "user_notifications")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class UserNotification {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "account_id", nullable = false, updatable = false)
    private Account account;

    @Enumerated(EnumType.STRING)
    @Column(name = "notification_type", nullable = false, length = 64)
    private NotificationType notificationType;

    @Column(name = "title", nullable = false, length = 120)
    private String title;

    @Column(name = "body", nullable = false, columnDefinition = "text")
    private String body;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "read_at")
    private Instant readAt;

    private UserNotification(
            Account account,
            NotificationType notificationType,
            String title,
            String body
    ) {
        this.account = Objects.requireNonNull(account);
        this.notificationType = Objects.requireNonNull(notificationType, "Notification type is required");
        this.title = requireText(title, "Title", 120);
        this.body = requireText(body, "Body", 2000);
    }

    public static UserNotification create(
            Account account,
            NotificationType notificationType,
            String title,
            String body
    ) {
        return new UserNotification(
                account,
                notificationType,
                title,
                body
        );
    }

    @PrePersist
    private void onCreate() {
        this.createdAt = Instant.now();
    }

    private static String requireText(
            String value,
            String field,
            int maxLength
    ) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(field + " is required");
        }
        String trimmed = value.trim();
        if (trimmed.length() > maxLength) {
            throw new IllegalArgumentException(field + " cannot exceed " + maxLength + " characters");
        }
        return trimmed;
    }
}
