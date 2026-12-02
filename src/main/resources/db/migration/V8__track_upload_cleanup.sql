ALTER TABLE file_versions
DROP CONSTRAINT ck_file_versions_status;

ALTER TABLE file_versions
    ADD CONSTRAINT ck_file_versions_status
        CHECK (status IN ('PENDING_UPLOAD', 'ACTIVE', 'CLEANUP_PENDING'));

ALTER TABLE file_versions
DROP CONSTRAINT ck_file_versions_activation;

ALTER TABLE file_versions
    ADD CONSTRAINT ck_file_versions_activation
        CHECK (
            (
                status IN ('PENDING_UPLOAD', 'CLEANUP_PENDING')
                    AND activated_at IS NULL
                )
                OR
            (
                status = 'ACTIVE'
                    AND activated_at IS NOT NULL
                )
            );

CREATE INDEX idx_file_versions_upload_cleanup
    ON file_versions (status, upload_url_expires_at, id)
    WHERE status IN ('PENDING_UPLOAD', 'CLEANUP_PENDING');