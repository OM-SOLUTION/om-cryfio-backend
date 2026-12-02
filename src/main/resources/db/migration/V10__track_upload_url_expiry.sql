ALTER TABLE file_versions
    ADD COLUMN upload_url_expiry_tracked BOOLEAN NOT NULL DEFAULT FALSE;