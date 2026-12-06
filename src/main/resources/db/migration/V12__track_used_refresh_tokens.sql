CREATE TABLE used_refresh_tokens
(
    id          UUID        PRIMARY KEY,
    token_hash  BYTEA       NOT NULL,
    session_id  UUID        NOT NULL,
    used_at     TIMESTAMPTZ NOT NULL,

    CONSTRAINT uq_used_refresh_tokens_hash
        UNIQUE (token_hash),

    CONSTRAINT fk_used_refresh_tokens_session
        FOREIGN KEY (session_id)
            REFERENCES account_sessions (id)
            ON DELETE CASCADE,

    CONSTRAINT ck_used_refresh_tokens_hash_size
        CHECK (OCTET_LENGTH(token_hash) = 32)
);

CREATE INDEX idx_used_refresh_tokens_session
    ON used_refresh_tokens (session_id);