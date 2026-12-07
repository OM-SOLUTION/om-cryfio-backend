ALTER TABLE resources
    ADD COLUMN deleted_at TIMESTAMPTZ;

ALTER TABLE resources
    ADD CONSTRAINT ck_resources_recycle_bin_files_only
        CHECK (deleted_at IS NULL OR resource_type = 'FILE');

CREATE INDEX idx_resources_recycle_bin_owner
    ON resources (owner_account_id, deleted_at)
    WHERE deleted_at IS NOT NULL;