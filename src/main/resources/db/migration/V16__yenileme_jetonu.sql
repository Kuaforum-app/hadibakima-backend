CREATE TABLE used_refresh_tokens (
    jti VARCHAR(36) PRIMARY KEY,
    family VARCHAR(36) NOT NULL,
    expires_at TIMESTAMP NOT NULL,
    revoked BOOLEAN NOT NULL DEFAULT FALSE
);
CREATE INDEX idx_used_refresh_family ON used_refresh_tokens (family);
CREATE INDEX idx_used_refresh_expires ON used_refresh_tokens (expires_at);
