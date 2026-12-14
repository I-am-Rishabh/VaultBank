-- =============================================================================
-- V7: audit log (phase 6).
-- Who did what, to which entity, for how much, from where, and when.
-- Written in the SAME transaction as the action it describes: if the action rolls
-- back, so does its audit row, and a committed action always has one.
-- =============================================================================

CREATE TABLE audit_logs (
    id           BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    occurred_at  TIMESTAMPTZ   NOT NULL,
    actor_id     BIGINT        REFERENCES users (id),  -- NULL: a scheduled job, or an anonymous caller
    action       VARCHAR(50)   NOT NULL,
    entity_type  VARCHAR(30)   NOT NULL,
    entity_id    VARCHAR(64),
    amount       NUMERIC(19,2),
    ip_address   VARCHAR(45),                          -- IPv6 max length
    user_agent   VARCHAR(255),
    details      VARCHAR(1000),

    CONSTRAINT ck_audit_amount CHECK (amount IS NULL OR amount >= 0)
);

-- admin search patterns: newest first overall, per actor, per entity, per action
CREATE INDEX idx_audit_occurred ON audit_logs (occurred_at DESC, id DESC);
CREATE INDEX idx_audit_actor    ON audit_logs (actor_id, occurred_at DESC);
CREATE INDEX idx_audit_entity   ON audit_logs (entity_type, entity_id);
CREATE INDEX idx_audit_action   ON audit_logs (action, occurred_at DESC);

-- Append-only, like the ledger: an audit trail that can be edited proves nothing.
-- (A DBA with superuser rights can still bypass this; production would also ship the
-- log to write-once storage. This stops the application itself, and accidents.)
CREATE FUNCTION forbid_audit_mutation() RETURNS trigger
LANGUAGE plpgsql AS $$
BEGIN
    RAISE EXCEPTION 'audit_logs is append-only: % is not allowed', TG_OP;
END;
$$;

CREATE TRIGGER trg_audit_logs_no_update_delete
    BEFORE UPDATE OR DELETE ON audit_logs
    FOR EACH ROW EXECUTE FUNCTION forbid_audit_mutation();

CREATE TRIGGER trg_audit_logs_no_truncate
    BEFORE TRUNCATE ON audit_logs
    FOR EACH STATEMENT EXECUTE FUNCTION forbid_audit_mutation();
