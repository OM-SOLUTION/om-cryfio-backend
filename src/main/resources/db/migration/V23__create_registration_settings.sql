CREATE TABLE registration_settings
(
    id           SMALLINT    PRIMARY KEY,
    mode         VARCHAR(16) NOT NULL,
    invite_code  VARCHAR(64),
    updated_at   TIMESTAMPTZ NOT NULL,
    lock_version BIGINT      NOT NULL DEFAULT 0,

    CONSTRAINT ck_registration_settings_single_row CHECK (id = 1),
    CONSTRAINT ck_registration_settings_mode CHECK (mode IN ('OPEN', 'INVITE_ONLY', 'CLOSED')),
    CONSTRAINT ck_registration_settings_invite_code CHECK (mode <> 'INVITE_ONLY' OR invite_code IS NOT NULL)
);