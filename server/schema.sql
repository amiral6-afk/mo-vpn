-- Schema for the MO VPN account backend (Cloudflare D1 / SQLite).
-- Apply with: npx wrangler d1 execute mo_vpn_account --file=./schema.sql --remote

CREATE TABLE IF NOT EXISTS users (
    id                    TEXT PRIMARY KEY,
    identifier_index      TEXT NOT NULL UNIQUE, -- HMAC-SHA256 blind index, never the raw address
    identifier_enc        TEXT NOT NULL,        -- AES-256-GCM ciphertext of the email/phone (v2: purpose-bound, v1: readable legacy)
    identifier_kind       TEXT NOT NULL,        -- 'email' | 'phone'
    identifier_mask       TEXT NOT NULL,        -- display value such as al***@example.com
    password_hash         TEXT,                 -- p2$100000$salt$hash (peppered PBKDF2), NULL for OTP-only accounts
    subscription_uuid_enc TEXT,                 -- AES-256-GCM ciphertext of the vless UUID
    plan_id               TEXT,
    plan_expires_at       INTEGER,              -- unix seconds
    traffic_total_bytes   INTEGER NOT NULL DEFAULT 0,
    traffic_used_bytes    INTEGER NOT NULL DEFAULT 0,
    status                TEXT NOT NULL DEFAULT 'active', -- 'active' | 'blocked'
    created_at            INTEGER NOT NULL,
    updated_at            INTEGER NOT NULL
);

CREATE TABLE IF NOT EXISTS sessions (
    token_hash   TEXT PRIMARY KEY, -- HMAC-SHA256 (keyed by MASTER_KEY) of the bearer token, the token itself is never stored
    user_id      TEXT NOT NULL,
    created_at   INTEGER NOT NULL,
    expires_at   INTEGER NOT NULL,
    last_seen_at INTEGER NOT NULL,
    ua_hash      TEXT,
    FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE
);
CREATE INDEX IF NOT EXISTS sessions_user ON sessions(user_id);
CREATE INDEX IF NOT EXISTS sessions_expiry ON sessions(expires_at);

CREATE TABLE IF NOT EXISTS otp_codes (
    id               TEXT PRIMARY KEY,
    identifier_index TEXT NOT NULL,
    purpose          TEXT NOT NULL, -- 'register' | 'login'
    code_hash        TEXT NOT NULL, -- HMAC-SHA256, the plain code is never stored
    attempts         INTEGER NOT NULL DEFAULT 0,
    expires_at       INTEGER NOT NULL,
    consumed_at      INTEGER,
    created_at       INTEGER NOT NULL
);
CREATE INDEX IF NOT EXISTS otp_lookup ON otp_codes(identifier_index, purpose, consumed_at);

CREATE TABLE IF NOT EXISTS plans (
    id            TEXT PRIMARY KEY,
    name          TEXT NOT NULL,
    duration_days INTEGER NOT NULL,
    traffic_gb    INTEGER NOT NULL,
    price         INTEGER NOT NULL,
    currency      TEXT NOT NULL DEFAULT 'IRT',
    popular       INTEGER NOT NULL DEFAULT 0,
    active        INTEGER NOT NULL DEFAULT 1,
    sort          INTEGER NOT NULL DEFAULT 0
);

CREATE TABLE IF NOT EXISTS orders (
    id                  TEXT PRIMARY KEY,
    user_id             TEXT NOT NULL,
    plan_id             TEXT NOT NULL,
    amount              INTEGER NOT NULL,
    currency            TEXT NOT NULL,
    -- 'pending' (waiting for the receipt) | 'awaiting_review' | 'paid' | 'rejected' | 'cancelled'
    status              TEXT NOT NULL DEFAULT 'pending',
    payment_url         TEXT,
    receipt_key         TEXT,                 -- object key in the RECEIPTS R2 bucket, never a URL
    receipt_mime        TEXT,                 -- sniffed content type: image/jpeg, image/png, image/webp
    review_note         TEXT,                 -- reason shown to the user after a rejection
    reviewed_at         INTEGER,              -- unix seconds of the approve/reject decision
    subscription_url_enc TEXT,                -- AES-256-GCM ciphertext of the link pasted by the admin
    fulfill_token       TEXT,                 -- one-shot guard that keeps approval + plan grant atomic
    created_at          INTEGER NOT NULL,
    paid_at             INTEGER,
    FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE
);
CREATE INDEX IF NOT EXISTS orders_user ON orders(user_id, created_at);
CREATE INDEX IF NOT EXISTS orders_status ON orders(status, created_at);

CREATE TABLE IF NOT EXISTS rate_limits (
    key          TEXT PRIMARY KEY,
    window_start INTEGER NOT NULL,
    count        INTEGER NOT NULL
);
-- Supports the periodic delete of expired windows.
CREATE INDEX IF NOT EXISTS rate_limits_window ON rate_limits(window_start);

-- Example plans. Edit prices before going live; INSERT OR IGNORE keeps manual edits.
INSERT OR IGNORE INTO plans (id, name, duration_days, traffic_gb, price, currency, popular, active, sort)
VALUES
    ('p1', '1 Month',  30,  50, 99000,  'IRT', 0, 1, 1),
    ('p3', '3 Months', 90, 150, 249000, 'IRT', 1, 1, 2),
    ('p6', '6 Months', 180, 300, 449000, 'IRT', 0, 1, 3);
