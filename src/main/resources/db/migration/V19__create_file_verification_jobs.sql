CREATE TABLE file_verification_jobs
(
    id                  UUID PRIMARY KEY,
    file_version_id     UUID NOT NULL UNIQUE,

    status              VARCHAR(20) NOT NULL,
    attempt_count       INTEGER NOT NULL DEFAULT 0,
    next_attempt_at     TIMESTAMPTZ NOT NULL,

    claim_token         UUID,
    claim_expires_at    TIMESTAMPTZ,

    created_at          TIMESTAMPTZ NOT NULL,
    updated_at          TIMESTAMPTZ NOT NULL,
    lock_version        BIGINT NOT NULL DEFAULT 0,

    CONSTRAINT fk_verification_job_file_version
        FOREIGN KEY (file_version_id)
            REFERENCES file_versions (id)
            ON DELETE CASCADE,

    CONSTRAINT ck_verification_job_status
        CHECK (status IN ('PENDING', 'IN_PROGRESS', 'COMPLETED', 'FAILED')),

    CONSTRAINT ck_verification_job_attempt_count
        CHECK (attempt_count >= 0),

    CONSTRAINT ck_verification_job_claim
        CHECK (
            (
                status = 'IN_PROGRESS'
                    AND claim_token IS NOT NULL
                    AND claim_expires_at IS NOT NULL
                )
                OR
            (
                status <> 'IN_PROGRESS'
                    AND claim_token IS NULL
                    AND claim_expires_at IS NULL
                )
            )
);

CREATE INDEX idx_verification_jobs_pending
    ON file_verification_jobs (next_attempt_at, id)
    WHERE status = 'PENDING';

CREATE INDEX idx_verification_jobs_expired_claim
    ON file_verification_jobs (claim_expires_at, id)
    WHERE status = 'IN_PROGRESS';