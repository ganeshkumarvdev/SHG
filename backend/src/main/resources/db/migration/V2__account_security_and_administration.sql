ALTER TABLE users ADD COLUMN must_change_password BOOLEAN NOT NULL DEFAULT TRUE;
ALTER TABLE user_roles ADD COLUMN revoked_at TIMESTAMPTZ;

-- Shared serialization point for privileged writes and the one-time bootstrap.
CREATE TABLE security_policy_lock (id INTEGER PRIMARY KEY CHECK (id = 1));
INSERT INTO security_policy_lock(id) VALUES (1);

CREATE TABLE login_rate_buckets (
    key_hash VARCHAR(64) PRIMARY KEY,
    window_start TIMESTAMPTZ NOT NULL,
    attempts INTEGER NOT NULL CHECK (attempts > 0)
);
CREATE INDEX ix_login_rate_buckets_window ON login_rate_buckets(window_start);
