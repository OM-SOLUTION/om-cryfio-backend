ALTER TABLE resources
    ADD COLUMN purge_started_at TIMESTAMPTZ;

ALTER TABLE resources
    ADD CONSTRAINT ck_resources_purge_requires_deletion
        CHECK (
            purge_started_at IS NULL
                OR deleted_at IS NOT NULL
            );

CREATE INDEX idx_resources_recycle_bin_purge
    ON resources (deleted_at, id)
    WHERE deleted_at IS NOT NULL;