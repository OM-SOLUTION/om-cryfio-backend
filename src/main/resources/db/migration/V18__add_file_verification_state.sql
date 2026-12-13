ALTER TABLE file_versions
    ADD COLUMN verification_etag VARCHAR(255);

ALTER TABLE file_versions
DROP CONSTRAINT ck_file_versions_status;

ALTER TABLE file_versions
    ADD CONSTRAINT ck_file_versions_status
        CHECK (
            status IN (
                       'PENDING_UPLOAD',
                       'VERIFYING',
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
                status IN (
                           'PENDING_UPLOAD',
                           'VERIFYING',
                           'CLEANUP_PENDING',
                           'CLEANED'
                    )
                    AND activated_at IS NULL
                )
                OR
            (
                status = 'ACTIVE'
                    AND activated_at IS NOT NULL
                )
            );

ALTER TABLE file_versions
    ADD CONSTRAINT ck_file_versions_verifying_etag
        CHECK (
            status <> 'VERIFYING'
                OR verification_etag IS NOT NULL
            );