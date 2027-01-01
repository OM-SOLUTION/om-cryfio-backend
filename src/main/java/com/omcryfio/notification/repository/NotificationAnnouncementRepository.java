package com.omcryfio.notification.repository;

import com.omcryfio.notification.domain.NotificationAnnouncement;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.UUID;

@Repository
public interface NotificationAnnouncementRepository extends JpaRepository<NotificationAnnouncement, UUID> {
    Optional<NotificationAnnouncement> findByIdempotencyKey(String idempotencyKey);

    @Modifying
    @Query(value = """
            INSERT INTO notification_announcements 
                (id,idempotency_key,title,body,audience,target_account_id,delivery_mode,status)
            VALUES (:id,:idempotencyKey,:title,:body,:audience,:targetAccountId,:deliveryMode,'PENDING')
            ON CONFLICT (idempotency_key) DO NOTHING
            """, nativeQuery = true)
    int insertIfAbsent(
            @Param("id") UUID id,
            @Param("idempotencyKey") String idempotencyKey,
            @Param("title") String title,
            @Param("body") String body,
            @Param("audience") String audience,
            @Param("targetAccountId") UUID targetAccountId,
            @Param("deliveryMode") String deliveryMode
    );

    @Modifying
    @Query(value = """
                INSERT INTO notification_announcement_recipients (announcement_id,account_id)
                SELECT :announcementId,account.id
                FROM accounts account
                WHERE account.status = 'ACTIVE'
            """, nativeQuery = true)
    int snapshotAllActiveRecipients(@Param("announcementId") UUID announcementId);

    @Modifying
    @Query(value = """
                INSERT INTO notification_announcement_recipients (announcement_id,account_id)
                SELECT :announcementId,account.id FROM accounts account
                WHERE account.id = :accountId
                    AND account.status = 'ACTIVE'
            """, nativeQuery = true)
    int snapshotAccountRecipient(
            @Param("announcementId") UUID announcementId,
            @Param("accountId") UUID accountId
    );

    @Query(value = """
                SELECT announcemnet.* FROM notification_announcements announcemnet
                WHERE announcemnet.status = 'PENDING'
                    AND announcemnet.delivery_mode = 'IN_APP'
                ORDER BY announcemnet.created_at,announcemnet.id
                LIMIT 1
                FOR UPDATE SKIP LOCKED 
            """, nativeQuery = true)
    Optional<NotificationAnnouncement> lockNextPendingInApp();

    @Modifying
    @Query(value = """
            INSERT INTO user_notifications (id,account_id,notification_type,title,body,created_at,announcement_id)
            SELECT gen_random_uuid(),recipient.account_id,'ADMIN_ANNOUNCEMENT',announcement.title,announcement.body,CURRENT_TIMESTAMP,announcement.id
            FROM notification_announcements announcement
            JOIN notification_announcement_recipients recipient
                ON recipient.announcement_id = announcement.id
            WHERE announcement.id = :announcementId
              AND announcement.status = 'PENDING'
              AND announcement.delivery_mode = 'IN_APP'
            ON CONFLICT (announcement_id, account_id) DO NOTHING
            """, nativeQuery = true)
    int createInboxItems(@Param("announcementId") UUID announcementId);

    @Modifying
    @Query(value = """
            UPDATE notification_announcements 
            SET status = 'COMPLETED', completed_at = CURRENT_TIMESTAMP
            WHERE id = :announcementId
                AND status = 'PENDING'
                AND delivery_mode = 'IN_APP'
            """, nativeQuery = true)
    int markCompleted(@Param("announcementId") UUID announcementId);
}
