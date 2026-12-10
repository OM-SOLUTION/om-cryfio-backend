CREATE TABLE device_refresh_proofs
(
    id          UUID         PRIMARY KEY,
    session_id  UUID         NOT NULL,
    proof_id    VARCHAR(128) NOT NULL,
    valid_until TIMESTAMPTZ  NOT NULL,

    CONSTRAINT fk_device_refresh_proofs_session
        FOREIGN KEY (session_id)
            REFERENCES account_sessions (id)
            ON DELETE CASCADE,

    CONSTRAINT uq_device_refresh_proofs_session_proof
        UNIQUE (session_id, proof_id)
);

CREATE INDEX idx_device_refresh_proofs_valid_until
    ON device_refresh_proofs (valid_until);