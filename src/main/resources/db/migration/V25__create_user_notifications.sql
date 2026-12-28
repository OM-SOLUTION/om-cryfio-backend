CREATE TABLE user_notifications
(
    id                UUID PRIMARY KEY,
    account_id        UUID         NOT NULL,
    notification_type VARCHAR(64)  NOT NULL,
    title             VARCHAR(120) NOT NULL,
    body              TEXT         NOT NULL,
    created_at        TIMESTAMPTZ  NOT NULL DEFAULT CURRENT_TIMESTAMP,
    read_at           TIMESTAMPTZ,

    CONSTRAINT fk_user_notifications_account
        FOREIGN KEY (account_id)
            REFERENCES accounts (id)
            ON DELETE CASCADE,

    CONSTRAINT ck_user_notifications_type
        CHECK (notification_type IN ('ADMIN_ANNOUNCEMENT')),

    CONSTRAINT ck_user_notifications_title
        CHECK (LENGTH(TRIM(title)) BETWEEN 1 AND 120),

    CONSTRAINT ck_user_notifications_body
        CHECK (LENGTH(TRIM(body)) BETWEEN 1 AND 2000)
);

CREATE INDEX idx_user_notifications_inbox
    ON user_notifications (account_id, created_at DESC, id DESC);

CREATE INDEX idx_user_notifications_unread
    ON user_notifications (account_id, created_at DESC, id DESC)
    WHERE read_at IS NULL;