ALTER TABLE file_versions
    ADD COLUMN upload_url_expiry_tracked BOOLEAN NOT NULL DEFAULT FALSE;

UPDATE file_versions
SET upload_url_expiry_tracked = TRUE
WHERE status = 'PENDING_UPLOAD';