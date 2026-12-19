CREATE TABLE audit_events
(
    id                UUID PRIMARY KEY,
    occurred_at       TIMESTAMPTZ NOT NULL,
    key_name          VARCHAR(32) NOT NULL,
    acting_user       VARCHAR(128),
    action            VARCHAR(64) NOT NULL,
    target_account_id UUID,
    result            VARCHAR(16) NOT NULL,
    details           JSONB,
    request_id        VARCHAR(64),
    ip_address        VARCHAR(45),

    CONSTRAINT ck_audit_events_result
        CHECK (result IN ('SUCCESS', 'DENIED', 'FAILED'))
);

CREATE INDEX idx_audit_events_occurred_at
    ON audit_events (occurred_at DESC, id DESC);

CREATE INDEX idx_audit_events_target
    ON audit_events (target_account_id, occurred_at DESC) WHERE target_account_id IS NOT NULL;

CREATE INDEX idx_audit_events_action
    ON audit_events (action, occurred_at DESC);

CREATE FUNCTION prevent_audit_event_update() RETURNS trigger
    LANGUAGE plpgsql AS
$$
BEGIN
    RAISE
EXCEPTION 'audit_events is append-only';
END;
$$;

CREATE TRIGGER trg_audit_events_no_update
    BEFORE UPDATE
    ON audit_events
    FOR EACH ROW
    EXECUTE FUNCTION prevent_audit_event_update();