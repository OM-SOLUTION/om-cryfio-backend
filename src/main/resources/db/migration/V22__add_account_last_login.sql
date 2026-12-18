ALTER TABLE accounts ADD COLUMN last_login_at TIMESTAMPTZ;

CREATE INDEX idx_accounts_created_at ON accounts (created_at DESC, id DESC);