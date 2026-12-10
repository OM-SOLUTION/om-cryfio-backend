ALTER TABLE account_sessions
    ADD COLUMN device_public_jwk VARCHAR(1024);

ALTER TABLE account_sessions
    ADD CONSTRAINT ck_account_sessions_device_public_jwk
        CHECK (
            device_public_jwk IS NULL
                OR CHAR_LENGTH(device_public_jwk) BETWEEN 1 AND 1024
            );