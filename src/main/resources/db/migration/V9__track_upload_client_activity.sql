ALTER TABLE file_versions
    ADD COLUMN last_client_activity_at TIMESTAMPTZ
        NOT NULL DEFAULT CURRENT_TIMESTAMP;