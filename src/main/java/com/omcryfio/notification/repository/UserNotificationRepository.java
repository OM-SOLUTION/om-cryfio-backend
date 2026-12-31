package com.omcryfio.notification.repository;

import com.omcryfio.notification.domain.UserNotification;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.UUID;

@Repository
public interface UserNotificationRepository extends JpaRepository<UserNotification, UUID> {
    Slice<UserNotification> findAllByAccount_IdOrderByCreatedAtDescIdDesc(UUID accountId, Pageable pageable);

    long countByAccount_IdAndReadAtIsNull(UUID accountId);

    boolean existsByIdAndAccount_Id(UUID id, UUID accountId);

    @Modifying
    @Query("""
            UPDATE UserNotification notification
            SET notification.readAt = :readAt
            WHERE notification.id = :notificationId
              AND notification.account.id = :accountId
              AND notification.readAt IS NULL
            """)
    int markAsRead(
            @Param("notificationId") UUID notificationId,
            @Param("accountId") UUID accountId,
            @Param("readAt") Instant readAt
    );

    @Modifying
    @Query("""
            UPDATE UserNotification notification
            SET notification.readAt = :readAt
            WHERE notification.account.id = :accountId
              AND notification.readAt IS NULL
            """)
    int markAllAsRead(
            @Param("accountId") UUID accountId,
            @Param("readAt") Instant readAt
    );
}
