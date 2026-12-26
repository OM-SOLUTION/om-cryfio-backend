ALTER TABLE accounts
    ADD COLUMN suspend_on_reactivation BOOLEAN NOT NULL DEFAULT FALSE;