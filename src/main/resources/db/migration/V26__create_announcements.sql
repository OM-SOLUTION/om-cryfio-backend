CREATE TABLE notification_announcements
(
    id                UUID PRIMARY KEY,
    idempotency_key   VARCHAR(128) NOT NULL UNIQUE,

    title             VARCHAR(120) NOT NULL,
    body              TEXT         NOT NULL,

    audience          VARCHAR(32)  NOT NULL,
    target_account_id UUID,
    delivery_mode     VARCHAR(32)  NOT NULL,

    status            VARCHAR(32)  NOT NULL DEFAULT 'PENDING',
    created_at        TIMESTAMPTZ  NOT NULL DEFAULT CURRENT_TIMESTAMP,
    completed_at      TIMESTAMPTZ,

    CONSTRAINT fk_announcement_target_account
        FOREIGN KEY (target_account_id)
            REFERENCES accounts (id)
            ON DELETE SET NULL,

    CONSTRAINT ck_announcement_title
        CHECK (LENGTH(TRIM(title)) BETWEEN 1 AND 120),

    CONSTRAINT ck_announcement_body
        CHECK (LENGTH(TRIM(body)) BETWEEN 1 AND 2000),

    CONSTRAINT ck_announcement_audience
        CHECK (audience IN ('ALL_ACTIVE', 'ACCOUNT')),

    CONSTRAINT ck_announcement_delivery_mode
        CHECK (delivery_mode IN ('IN_APP', 'PUSH', 'IN_APP_AND_PUSH')),

    CONSTRAINT ck_announcement_status
        CHECK (status IN ('PENDING', 'COMPLETED', 'FAILED'))
);

CREATE TABLE notification_announcement_recipients
(
    announcement_id UUID NOT NULL,
    account_id      UUID NOT NULL,

    PRIMARY KEY (announcement_id, account_id),

    CONSTRAINT fk_announcement_recipient_announcement
        FOREIGN KEY (announcement_id)
            REFERENCES notification_announcements (id)
            ON DELETE CASCADE,

    CONSTRAINT fk_announcement_recipient_account
        FOREIGN KEY (account_id)
            REFERENCES accounts (id)
            ON DELETE CASCADE
);

CREATE INDEX idx_announcements_pending
    ON notification_announcements (created_at, id) WHERE status = 'PENDING';

ALTER TABLE user_notifications
    ADD COLUMN announcement_id UUID;

ALTER TABLE user_notifications
    ADD CONSTRAINT fk_user_notification_announcement
        FOREIGN KEY (announcement_id)
            REFERENCES notification_announcements (id)
            ON DELETE SET NULL;

ALTER TABLE user_notifications
    ADD CONSTRAINT uq_user_notification_announcement_account
        UNIQUE (announcement_id, account_id);