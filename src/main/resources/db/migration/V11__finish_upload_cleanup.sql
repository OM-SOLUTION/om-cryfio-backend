ALTER TABLE file_versions
    ADD COLUMN last_cleanup_attempt_at TIMESTAMPTZ;

ALTER TABLE file_versions
DROP CONSTRAINT ck_file_versions_status;

ALTER TABLE file_versions
    ADD CONSTRAINT ck_file_versions_status
        CHECK (
            status IN (
                       'PENDING_UPLOAD',
                       'ACTIVE',
                       'CLEANUP_PENDING',
                       'CLEANED'
                )
            );

ALTER TABLE file_versions
DROP CONSTRAINT ck_file_versions_activation;

ALTER TABLE file_versions
    ADD CONSTRAINT ck_file_versions_activation
        CHECK (
            (
                status IN ('PENDING_UPLOAD', 'CLEANUP_PENDING', 'CLEANED')
                    AND activated_at IS NULL
                )
                OR
            (
                status = 'ACTIVE'
                    AND activated_at IS NOT NULL
                )
            );

CREATE INDEX idx_file_versions_cleanup_retry
    ON file_versions (
        (COALESCE(last_cleanup_attempt_at, upload_url_expires_at)),
        id
    )
    WHERE status = 'CLEANUP_PENDING'
      AND upload_url_expiry_tracked = TRUE;