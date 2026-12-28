# MO VPN account backend (Cloudflare Workers + D1)

Minimal, dependency-free account service for the v2rayNG-based client. It runs entirely on
Cloudflare (Worker + D1). No npm packages are needed at runtime; Wrangler is only used to deploy.

## What it does

| Area | Implementation |
| --- | --- |
| Accounts | Email or phone identifier, PBKDF2-SHA256 (100 000 iterations, the Workers ceiling) over a MASTER_KEY pepper, 16 byte salt per user |
| OTP | 6 digits, HMAC-SHA256 hash at rest, 5 minute TTL, 5 attempts, 60 s resend window |
| Sessions | 256-bit random bearer token, only an HMAC-SHA256 hash (keyed by MASTER_KEY) is stored, 30 day TTL |
| At rest | AES-256-GCM with a key derived from MASTER_KEY and the field name as additional data, for the identifier, the vless UUID and the pasted subscription link; HMAC blind index for lookups |
| Plans | Table-driven, three seeded plans |
| Orders | Pending → awaiting review → paid/rejected; fulfilment extends the plan |
| Payment | Card-to-card: owner card page, receipt upload to R2, owner review, pasted subscription link |
| Enforcement | `evaluateEntitlement` gates every credential; node sync list + traffic reporting |
| Admin | Token-protected JSON API plus a focused RTL panel at `/admin` for receipt review; opening the bare Worker URL in a browser redirects there |

## Deploy

```bash
cd server
npm install

# 1. Create the database and copy the printed database_id into wrangler.toml
npx wrangler d1 create mo_vpn_account

# 2. Apply the schema (creates tables and seeds the example plans)
npx wrangler d1 execute mo_vpn_account --file=./schema.sql --remote

# 3. Create the private bucket that stores transfer receipts
npx wrangler r2 bucket create mo-vpn-receipts

# 4. Secrets. MASTER_KEY must be 32 random bytes, base64 encoded.
node -e "console.log(require('crypto').randomBytes(32).toString('base64'))"   # MASTER_KEY
node -e "console.log(require('crypto').randomBytes(32).toString('hex'))"      # ADMIN_TOKEN
node -e "console.log(require('crypto').randomBytes(32).toString('hex'))"      # SYNC_TOKEN

npx wrangler secret put MASTER_KEY
npx wrangler secret put ADMIN_TOKEN
npx wrangler secret put SYNC_TOKEN           # used by the VPN node, never by the app
npx wrangler secret put OTP_WEBHOOK_URL      # optional: your SMS/Email/Telegram sender
npx wrangler secret put PAYMENT_CARD_NUMBER  # owner card, digits only
npx wrangler secret put PAYMENT_CARD_HOLDER  # name printed on the card
npx wrangler secret put PAYMENT_CARD_BANK    # bank name
npx wrangler secret put PAYMENT_NOTES        # optional JSON array or "|" separated notes

# 5. Set VLESS_HOST / VLESS_PORT / VLESS_WS_PATH / SUPPORT_* in wrangler.toml, then deploy
npx wrangler deploy
```

Upgrading an existing database (orders created before the manual payment flow) needs the
migration once, before the new Worker receives traffic:

```bash
npx wrangler d1 execute mo_vpn_account --file=./migrations/0002_card_payments.sql --remote
```

Changing `MASTER_KEY` invalidates every stored identifier, UUID and blind index. Rotate it only
with a migration.

### OTP delivery

The Worker cannot send SMS or email by itself. Set `OTP_WEBHOOK_URL` to an endpoint you control; it
receives:

```json
{ "kind": "phone", "identifier": "98912...", "code": "123456", "purpose": "login" }
```

Forward that to your SMS gateway or a Telegram bot. Until it is configured, codes are generated and
stored but not delivered. `DEV_MODE = "1"` returns `devCode` in the response - local testing only.

### Payment: manual card-to-card

1. The app calls `GET /api/v1/payment/info` and shows `PAYMENT_NOTES` plus the owner card. The card
   number is only returned to a signed-in account, never from an unauthenticated route.
2. The user transfers the plan amount and uploads a receipt. The app compresses it to JPEG and sends
   raw bytes to `POST /api/v1/orders/:id/receipt`. The Worker sniffs the signature (JPG/PNG/WebP),
   caps the body at 3 MB, writes it to the private `RECEIPTS` bucket under a random key and moves the
   order to `awaiting_review`. SVG, HTML and every other file type are refused.
3. Open `https://<worker>/` (or `https://<worker>/admin`) in a browser, paste `ADMIN_TOKEN` once, and choose **در انتظار بررسی**. The panel
   loads each receipt with the token in a header (never in the image URL), so the bucket stays
   private. Review the photo and either:
   - paste the subscription link (`https://` or a `vless://`/`vmess://`/`trojan://`/`ss://`/
     `hysteria2://`/`tuic://` URI) and press **تأیید پرداخت**; or
   - write a reason and press **رد رسید**; the user sees the reason and can upload again.
4. Approval stores the link AES-256-GCM encrypted, marks the order paid and extends the plan in one
   atomic D1 batch. `GET /me` returns the pasted link instead of the generated vless URI while the
   account is entitled; when the plan lapses the link is withheld again.
5. The user's app shows the stage (`pending`, `awaiting_review`, `rejected`, `paid`) and the review
   note, and polls `GET /api/v1/orders/:id`.

The admin token is kept in `sessionStorage`; it is never written to `localStorage`, a cookie or a
URL. The panel is a static shell with a strict CSP and every dynamic value is inserted as text.

`PAYMENT_URL_TEMPLATE` is still supported for a gateway redirect and is copied into the order with
`{order}` and `{amount}` replaced. The admin can also fulfil an order without a receipt link with:

```bash
curl -X POST https://<worker>/api/v1/admin/orders/<order-id>/paid \
  -H "x-admin-token: $ADMIN_TOKEN"
```

When you add an automatic gateway callback, verify its signature, order id, amount and currency
before calling the fulfilment path; an unsigned callback turns every order into a free plan.

## API

All responses are JSON. Errors look like `{ "error": { "code": "...", "message": "..." } }`.
Authentication uses `Authorization: Bearer <token>`.

| Method | Path | Body | Notes |
| --- | --- | --- | --- |
| GET | `/` | - | redirects to `/admin`, the owner panel in a browser |
| GET | `/api/v1/health` | - | liveness |
| GET | `/api/v1/plans` | - | active plans |
| POST | `/api/v1/auth/otp/request` | `{identifier, purpose}` | rate limited 3 / 10 min / identifier |
| POST | `/api/v1/auth/register` | `{identifier, code, password}` | password >= 8 chars, not digits only |
| POST | `/api/v1/auth/login` | `{identifier, password}` | rate limited 10 / 15 min |
| POST | `/api/v1/auth/login/otp` | `{identifier, code}` | passwordless sign-in |
| POST | `/api/v1/auth/password/reset` | `{identifier, code, password}` | OTP purpose `reset`, revokes all sessions |
| POST | `/api/v1/auth/logout` | - | deletes the session |
| GET | `/api/v1/me` | - | user, plan, traffic, subscription URI, open order, support links |
| GET | `/api/v1/payment/info` | - | owner card and payment notes, signed-in users only |
| GET | `/api/v1/orders` | - | last 20 orders |
| GET | `/api/v1/orders/:id` | - | one order and its review stage, owner only |
| POST | `/api/v1/orders` | `{plan_id}` | creates a pending order |
| POST | `/api/v1/orders/:id/receipt` | raw image | `image/jpeg`, `image/png` or `image/webp`, max 3 MB |
| GET | `/admin` | - | static RTL review panel; paste `ADMIN_TOKEN` in the page |
| GET | `/api/v1/admin/users` | - | `x-admin-token`, last 50 users |
| GET | `/api/v1/admin/orders?status=awaiting_review` | - | `x-admin-token`, with user mask and plan name |
| GET | `/api/v1/admin/orders/:id/receipt` | - | `x-admin-token`, streams the private receipt image |
| POST | `/api/v1/admin/orders/:id/approve` | `{subscription_url, note?}` | `x-admin-token`, approves and activates |
| POST | `/api/v1/admin/orders/:id/reject` | `{note}` | `x-admin-token`, rejection reason for the user |
| POST | `/api/v1/admin/orders/:id/paid` | - | `x-admin-token`, fulfils without a pasted link |
| POST | `/api/v1/admin/users/:id/plan` | `{plan_id}` | `x-admin-token`, manual grant, resets traffic |
| POST | `/api/v1/admin/users/:id/traffic` | `{used_bytes}` | `x-admin-token` |
| POST | `/api/v1/admin/users/:id/status` | `{status}` | `active` or `blocked`, blocking rotates the UUID |
| POST | `/api/v1/admin/users/:id/revoke` | - | `x-admin-token`, rotates the UUID |
| GET | `/api/v1/internal/subscriptions` | - | `x-sync-token`, paged `?cursor=&limit=`, node client list |
| POST | `/api/v1/internal/usage` | `{entries: [{user_id, bytes}]}` | `x-sync-token`, adds metered bytes |

`/api/v1/me` also returns `support: {telegram, email}` and a `vless://` subscription URI built from
`VLESS_HOST`, `VLESS_PORT`, `VLESS_SNI` and `VLESS_WS_PATH`. The URI contains the user UUID, so it is
only returned while `plan.active` is true. `plan.active` requires all of: a plan row, an account that
is not blocked, an expiry in the future, and `traffic_used_bytes < traffic_total_bytes`.
`plan.reason` names the failing condition (`active`, `no_plan`, `expired`, `traffic_exhausted`,
`blocked`).

## Enforcement (required)

The account API is the control plane; it cannot stop a client whose UUID a VPN node still accepts.
Two things close that gap:

1. **Node pulls the client list.** Call `GET /api/v1/internal/subscriptions` with `x-sync-token` every
   minute, follow `nextCursor` to the end, and replace the vless inbound's `clients` array with the
   entries where `active` is true. Removing an entry is what revokes access when a plan expires, is
   exhausted, or is blocked.
2. **Node reports usage.** POST `{entries: [{user_id, bytes}]}` to `/api/v1/internal/usage`. The
   counter is added atomically, and the next `/me` or node sync sees `traffic_exhausted`.

A user who never pays has no plan, so their UUID is never in the active list. A user whose plan lapses
is dropped on the next sync even though the app still holds the old URI. `POST /admin/users/:id/revoke`
rotates the UUID for a leaked or shared configuration; a block also rotates it automatically.

If your node does not run this sync, plan state is only cosmetic: the UUID it copied on the first day
keeps working forever. Any node deployment must run the loop before selling plans.

## Security model

- Passwords never leave the Worker in any form. They are stored as PBKDF2-SHA256 (100,000 rounds, the
  maximum the deployed Workers runtime allows) of an HMAC-SHA256 pepper derived from `MASTER_KEY`,
  with a per-user salt. A dumped `users` table alone cannot be brute-forced offline without the
  Worker secret. Rows from the first `p1` format (no pepper) still verify and are rewritten to
  `p2` on the first successful sign-in.
- OTP codes are stored as HMAC-SHA256 over `identifier_index:purpose:code`; the plain code exists only
  in memory and in the webhook call.
- Identifiers are stored twice: an AES-256-GCM ciphertext for display and an HMAC blind index for
  lookup. A database dump alone cannot enumerate accounts.
- Session tokens are random 256-bit values; the table holds only an HMAC-SHA256 under a
  `MASTER_KEY`-derived key (`sessionTokenHash`). Rotating `MASTER_KEY` or upgrading from the
  earlier plain `sha256("session:" + token)` format signs every existing session out once.
- Every encrypted column uses its own AES-256-GCM key derived from `MASTER_KEY` and the column
  name as additional authenticated data (`v2:` payloads). A ciphertext copied into another column
  or row does not decrypt. Earlier `v1` rows stay readable.
- Comparisons of codes and admin tokens are constant time; failures are logged as codes, never values.
- Login and OTP responses do not reveal whether a password or an account exists beyond the codes needed
  for the user flow; per-identifier and per-IP counters throttle brute force.
- Counters and the OTP attempt cap are single atomic statements. A parallel client cannot exceed them,
  and a second use of the same correct code loses the race and is rejected.
- Login always pays the PBKDF2 cost, even for an unknown account, so response time is not an
  account-existence oracle.
- A password reset revokes every existing session before issuing the new one.
- `DEV_MODE` only echoes a code when the request is addressed to a loopback host, even if the flag is
  left enabled by mistake.
- `OTP_WEBHOOK_URL` must be `https` (loopback excepted) because the payload contains a live code.
- No secret, token, password, OTP or subscription URI is written to `console`.
- `SYNC_TOKEN` is separate from `ADMIN_TOKEN`. If it is missing or shorter than 32 characters, every
  `/internal` route answers 401 instead of accepting an empty header.
- A credential is issued only through `evaluateEntitlement`; the expiry date alone is not enough.
- Receipts live in a private R2 bucket, are addressed by a random server-generated key, and are
  only streamed through the token-protected admin route. A user cannot list, read or overwrite
  another order's receipt; a foreign order id answers 404, exactly like a missing one.
- Receipt bytes are identified by their magic bytes, not the client `Content-Type`, so an HTML or
  SVG payload cannot be stored as an image and later served as active content. The admin response
  always sends `nosniff` and a `default-src 'none'` CSP.
- The subscription link pasted by the admin is validated against an allow-list of schemes and
  stored AES-256-GCM encrypted. Approval and plan extension run in one atomic D1 batch guarded by
  a one-shot `fulfill_token`, so a repeated tap cannot extend the plan twice.
- Every admin route is rate limited before the token is compared, and the panel keeps the token in
  `sessionStorage` only.

`npm run test` runs the pure-function smoke test, and `npm run probe -- --base <url>` runs an
authorized attack probe (rate-limit concurrency, OTP brute force, IDOR, injection, oversized bodies,
password-reset revocation, billing isolation). The probe refuses non-loopback targets unless `--force`
is passed.

`npm run entitlement -- --base <url> --admin-token <token> --sync-token <token>` drives the whole
billing lifecycle against `wrangler dev` and asserts that an unpaid, exhausted, revoked or blocked
account is refused by both `/me` and the node sync. It needs the two tokens because it changes state.

`npm run payment -- --base <url> --admin-token <token>` exercises the manual flow end to end: card
details, receipt sniffing and size cap, cross-account isolation, admin review, link approval,
rejection with a note and a resend. It needs `DEV_MODE=1` to register its test accounts.

## Known limitations

- Traffic counters only grow through `/api/v1/internal/usage` or an admin call. Until the node's
  report loop runs, the quota cannot be enforced (see **Enforcement** above).
- Card-to-card approval is human. There is no automatic gateway signature, so the owner must match
  the receipt amount and reference to the order before pressing approve.
- One UUID is not bound to one device. A paying user who shares the URI lets others connect until the
  plan ends or an admin calls `revoke`; per-device limits need a node-side IP/concurrency counter.
- Rejected receipts are kept in R2 for audit until the user replaces them. Add a scheduled cleanup if
  your jurisdiction requires deletion after a fixed period.
