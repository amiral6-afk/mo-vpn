-- Adds the manual card-to-card payment flow to an existing database.
-- Apply once after the first schema: npx wrangler d1 execute mo_vpn_account --file=./migrations/0002_card_payments.sql --remote
-- SQLite has no "ADD COLUMN IF NOT EXISTS", so running this twice fails on the first statement.
ALTER TABLE orders ADD COLUMN receipt_key TEXT;
ALTER TABLE orders ADD COLUMN receipt_mime TEXT;
ALTER TABLE orders ADD COLUMN review_note TEXT;
ALTER TABLE orders ADD COLUMN reviewed_at INTEGER;
ALTER TABLE orders ADD COLUMN subscription_url_enc TEXT;
ALTER TABLE orders ADD COLUMN fulfill_token TEXT;
