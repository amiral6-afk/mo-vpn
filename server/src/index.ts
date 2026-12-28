import type { Env, ExecutionContext, D1Database } from './types.ts'
import {
  decryptAtRest,
  encryptAtRest,
  hashPassword,
  hmacHex,
  passwordNeedsRehash,
  randomDigits,
  randomToken,
  sha256Hex,
  timingSafeEqual,
  verifyPassword
} from './crypto.ts'
import {
  ApiError,
  adminTokenValid,
  applyCors,
  assert,
  bearerToken,
  clientIp,
  errorResponse,
  hitRateLimit,
  html,
  identifierIndex,
  isLocalRequest,
  json,
  maskIdentifier,
  normalizeIdentifier,
  nowSeconds,
  optionalString,
  readJson,
  requireString,
  sessionTokenHash,
  syncTokenValid,
  type IdentifierKind,
  type NormalizedIdentifier
} from './util.ts'
import { ADMIN_PANEL_HTML } from './admin.ts'

const OTP_TTL_SECONDS = 5 * 60
const OTP_MAX_ATTEMPTS = 5
const OTP_RESEND_SECONDS = 60
const SESSION_TTL_DAYS_DEFAULT = 30
const GB = 1024 * 1024 * 1024
/** Page size bounds for the machine sync endpoint. */
const SYNC_PAGE_DEFAULT = 100
const SYNC_PAGE_MAX = 500
/** Upper bounds for one usage report, sized to fit inside MAX_BODY_BYTES. */
const USAGE_ENTRIES_MAX = 100
const USAGE_BYTES_MAX = 1024 * GB
/** A receipt is one compressed photo; 3 MB is far more than the app ever sends. */
const MAX_RECEIPT_BYTES = 3 * 1024 * 1024
const PAYMENT_NOTES_MAX = 8
const PAYMENT_NOTE_MAX_CHARS = 300
const SUBSCRIPTION_LINK_MAX = 4096
/** Link schemes an admin may paste as the delivered subscription. */
const SUBSCRIPTION_SCHEMES = new Set([
  'https:',
  'vless:',
  'vmess:',
  'trojan:',
  'ss:',
  'hysteria2:',
  'hy2:',
  'tuic:'
])
/** Purposes an OTP code can be issued for. */
type OtpPurpose = 'register' | 'login' | 'reset'
/**
 * A real PBKDF2 hash that no submitted password matches. Login verifies against it when the
 * account is unknown or password-less, so response time does not reveal which identifiers exist.
 * Built on first use: the Workers runtime forbids random-number generation in global scope.
 */
let dummyPasswordHash: Promise<string> | null = null
function timingEqualizerHash(masterKey: string): Promise<string> {
  dummyPasswordHash ??= hashPassword(masterKey, 'timing-equalizer-not-a-real-password')
  return dummyPasswordHash
}

interface UserRow {
  id: string
  identifier_enc: string
  identifier_kind: string
  identifier_mask: string
  password_hash: string | null
  subscription_uuid_enc: string | null
  plan_id: string | null
  plan_expires_at: number | null
  traffic_total_bytes: number
  traffic_used_bytes: number
  status: string
  created_at: number
  updated_at: number
}

interface PlanRow {
  id: string
  name: string
  duration_days: number
  traffic_gb: number
  price: number
  currency: string
  popular: number
  active: number
  sort: number
}

interface OrderRow {
  id: string
  user_id: string
  plan_id: string
  amount: number
  currency: string
  status: string
  payment_url: string | null
  receipt_key: string | null
  receipt_mime: string | null
  review_note: string | null
  reviewed_at: number | null
  subscription_url_enc: string | null
  fulfill_token: string | null
  created_at: number
  paid_at: number | null
}

type OrderWithPlan = OrderRow & { plan_name?: string | null }

type Handler = (request: Request, env: Env, ctx: ExecutionContext, params: string[]) => Promise<Response>

const routes: Array<{ method: string; pattern: RegExp; keys: string[]; handler: Handler }> = []

function route(method: string, path: string, handler: Handler): void {
  const keys: string[] = []
  const pattern = new RegExp(
    '^' +
      path.replace(/:([a-zA-Z]+)/g, (_, key: string) => {
        keys.push(key)
        return '([A-Za-z0-9_-]+)'
      }) +
      '$'
  )
  routes.push({ method, pattern, keys, handler })
}

export default {
  async fetch(request: Request, env: Env, ctx: ExecutionContext): Promise<Response> {
    const url = new URL(request.url)
    if (request.method === 'OPTIONS') {
      return applyCors(new Response(null, { status: 204 }), request, env)
    }
    let response: Response
    try {
      const path = url.pathname.replace(/\/+$/, '') || '/'
      response = await dispatch(request, env, ctx, path)
    } catch (error) {
      if (error instanceof ApiError) {
        response = errorResponse(error)
      } else {
        console.error('unhandled_error', error instanceof Error ? error.message : 'unknown')
        response = errorResponse(new ApiError(500, 'server_error', 'Unexpected server error'))
      }
    }
    return applyCors(response, request, env)
  }
}

async function dispatch(request: Request, env: Env, ctx: ExecutionContext, path: string): Promise<Response> {
  for (const candidate of routes) {
    if (candidate.method !== request.method) continue
    const match = candidate.pattern.exec(path)
    if (!match) continue
    const params = candidate.keys.map((key, index) => match[index + 1])
    return candidate.handler(request, env, ctx, params)
  }
  throw new ApiError(404, 'not_found', 'Route not found')
}

// ---------------------------------------------------------------- helpers

function sessionTtlSeconds(env: Env): number {
  const days = Number.parseInt(env.SESSION_TTL_DAYS ?? '', 10)
  const safeDays = Number.isFinite(days) && days > 0 && days <= 365 ? days : SESSION_TTL_DAYS_DEFAULT
  return safeDays * 24 * 60 * 60
}

async function loadUserById(db: D1Database, userId: string): Promise<UserRow | null> {
  return db.prepare('SELECT * FROM users WHERE id = ?').bind(userId).first<UserRow>()
}

async function findUserByIdentifier(env: Env, identifier: NormalizedIdentifier): Promise<UserRow | null> {
  const index = await identifierIndex(env, identifier)
  return env.DB.prepare('SELECT * FROM users WHERE identifier_index = ?').bind(index).first<UserRow>()
}

async function createSession(env: Env, userId: string, request: Request): Promise<{ token: string; expiresAt: number }> {
  const token = randomToken(32)
  const tokenHash = await sessionTokenHash(env.MASTER_KEY, token)
  const now = nowSeconds()
  const expiresAt = now + sessionTtlSeconds(env)
  const uaHash = await sha256Hex(request.headers.get('user-agent') ?? '')
  // Drop this account's dead sessions before adding a new one.
  await env.DB.prepare('DELETE FROM sessions WHERE user_id = ? AND expires_at <= ?').bind(userId, now).run()
  await env.DB.prepare(
    'INSERT INTO sessions (token_hash, user_id, created_at, expires_at, last_seen_at, ua_hash) VALUES (?, ?, ?, ?, ?, ?)'
  )
    .bind(tokenHash, userId, now, expiresAt, now, uaHash)
    .run()
  return { token, expiresAt }
}

async function requireUser(env: Env, request: Request): Promise<{ userId: string; user: UserRow }> {
  const token = bearerToken(request)
  assert(token, 401, 'unauthorized', 'Sign in required')
  const tokenHash = await sessionTokenHash(env.MASTER_KEY, token)
  const session = await env.DB.prepare('SELECT user_id, expires_at FROM sessions WHERE token_hash = ?')
    .bind(tokenHash)
    .first<{ user_id: string; expires_at: number }>()
  assert(session, 401, 'unauthorized', 'Sign in required')
  assert(session!.expires_at > nowSeconds(), 401, 'session_expired', 'Session expired')
  const user = await loadUserById(env.DB, session!.user_id)
  assert(user, 401, 'unauthorized', 'Sign in required')
  assert(user!.status === 'active', 403, 'account_blocked', 'Account is not active')
  await env.DB.prepare('UPDATE sessions SET last_seen_at = ? WHERE token_hash = ?')
    .bind(nowSeconds(), tokenHash)
    .run()
  return { userId: user!.id, user: user! }
}

/**
 * Guards the machine endpoints used by the VPN node.
 *
 * The rate limit runs before the token check so a token-guessing client is throttled even
 * while every guess is wrong. The node authenticates with a header, never with a session.
 */
async function requireSync(request: Request, env: Env): Promise<void> {
  const limit = await hitRateLimit(env, `sync:ip:${clientIp(request)}`, 240, 60)
  if (!limit.allowed) throw new ApiError(429, 'rate_limited', `Too many requests. Try again in ${limit.retryAfterSeconds} seconds.`)
  assert(syncTokenValid(request, env), 401, 'unauthorized', 'Sync token required')
}

/**
 * Guards every `/admin` route. The limit runs before the token comparison, so a client that
 * guesses tokens is throttled instead of being able to try thousands of values per minute.
 */
async function requireAdmin(request: Request, env: Env): Promise<void> {
  const limit = await hitRateLimit(env, `admin:ip:${clientIp(request)}`, 240, 60)
  if (!limit.allowed) throw new ApiError(429, 'rate_limited', `Too many requests. Try again in ${limit.retryAfterSeconds} seconds.`)
  assert(adminTokenValid(request, env), 401, 'unauthorized', 'Admin token required')
}

/** Owner card, digits only. An unset or malformed value disables the manual payment page. */
function paymentCardNumber(env: Env): string | null {
  const digits = (env.PAYMENT_CARD_NUMBER ?? '').replace(/[^\d]/g, '')
  return /^\d{16}$/.test(digits) ? digits : null
}

/** Extra notes come from a JSON array or a `|` separated value; both are bounded and trimmed. */
function parsePaymentNotes(raw: string | undefined): string[] {
  if (!raw) return []
  let values: unknown[] = []
  try {
    const parsed: unknown = JSON.parse(raw)
    if (Array.isArray(parsed)) values = parsed
  } catch {
    values = raw.split('|')
  }
  return values
    .filter((value): value is string => typeof value === 'string')
    .map((value) => value.trim().slice(0, PAYMENT_NOTE_MAX_CHARS))
    .filter(Boolean)
    .slice(0, PAYMENT_NOTES_MAX)
}

/** Stable JSON for one order. The R2 key is never exposed; only whether a receipt exists. */
function orderJson(order: OrderWithPlan): Record<string, unknown> {
  return {
    id: order.id,
    planId: order.plan_id,
    planName: order.plan_name ?? null,
    amount: order.amount,
    currency: order.currency,
    status: order.status,
    paymentUrl: order.payment_url,
    createdAt: order.created_at,
    paidAt: order.paid_at,
    reviewedAt: order.reviewed_at ?? null,
    reviewNote: order.review_note ?? null,
    hasReceipt: Boolean(order.receipt_key)
  }
}

/**
 * Loads one order by id and owner.
 *
 * Filtering by `user_id` in SQL, not after the fetch, keeps another account's order
 * indistinguishable from a missing one (and avoids an IDOR on receipts).
 */
async function loadOrderForUser(db: D1Database, orderId: string, userId: string): Promise<OrderWithPlan | null> {
  return db
    .prepare(
      `SELECT o.*, p.name AS plan_name FROM orders o LEFT JOIN plans p ON p.id = o.plan_id
       WHERE o.id = ? AND o.user_id = ?`
    )
    .bind(orderId, userId)
    .first<OrderWithPlan>()
}

interface SniffedImage {
  mime: 'image/jpeg' | 'image/png' | 'image/webp'
  ext: 'jpg' | 'png' | 'webp'
}

/**
 * Identifies an image from its first bytes instead of trusting the client's Content-Type.
 * Only the three formats the app produces are accepted; SVG and other active content are not
 * images for this purpose.
 */
function sniffImage(bytes: Uint8Array): SniffedImage | null {
  if (bytes.length >= 3 && bytes[0] === 0xff && bytes[1] === 0xd8 && bytes[2] === 0xff) {
    return { mime: 'image/jpeg', ext: 'jpg' }
  }
  if (
    bytes.length >= 8 &&
    bytes[0] === 0x89 &&
    bytes[1] === 0x50 &&
    bytes[2] === 0x4e &&
    bytes[3] === 0x47 &&
    bytes[4] === 0x0d &&
    bytes[5] === 0x0a &&
    bytes[6] === 0x1a &&
    bytes[7] === 0x0a
  ) {
    return { mime: 'image/png', ext: 'png' }
  }
  if (
    bytes.length >= 12 &&
    bytes[0] === 0x52 && // R
    bytes[1] === 0x49 && // I
    bytes[2] === 0x46 && // F
    bytes[3] === 0x46 && // F
    bytes[8] === 0x57 && // W
    bytes[9] === 0x45 && // E
    bytes[10] === 0x42 && // B
    bytes[11] === 0x50 // P
  ) {
    return { mime: 'image/webp', ext: 'webp' }
  }
  return null
}

/**
 * Validates the subscription link the owner pastes after reviewing a receipt.
 *
 * The link is shown to the user and opened by the app, so a `javascript:` or `data:` value
 * must never be stored. Plain HTTP is refused because the link carries the account credential.
 */
function validateSubscriptionLink(raw: string): string {
  assert(raw.length <= SUBSCRIPTION_LINK_MAX, 400, 'invalid_field', 'subscription_url is too long')
  assert(
    !/[\s\u0000-\u001f\u007f]/.test(raw),
    400,
    'invalid_field',
    'subscription_url contains invalid characters'
  )
  const match = /^([a-z][a-z0-9+.-]*):\/\//i.exec(raw)
  const scheme = match ? `${match[1].toLowerCase()}:` : ''
  assert(SUBSCRIPTION_SCHEMES.has(scheme), 400, 'invalid_field', 'subscription_url uses an unsupported scheme')
  if (scheme === 'https:') {
    let parsed: URL
    try {
      parsed = new URL(raw)
    } catch {
      throw new ApiError(400, 'invalid_field', 'subscription_url is not a valid URL')
    }
    assert(!parsed.username && !parsed.password, 400, 'invalid_field', 'subscription_url must not contain credentials')
  }
  return raw
}

async function issueOtp(env: Env, identifier: NormalizedIdentifier, purpose: OtpPurpose): Promise<{ code: string; resendIn: number }> {
  const index = await identifierIndex(env, identifier)
  const code = randomDigits(6)
  const codeHash = await hmacHex(env.MASTER_KEY, 'otp', `${index}:${purpose}:${code}`)
  const now = nowSeconds()
  await env.DB.prepare('UPDATE otp_codes SET consumed_at = ? WHERE identifier_index = ? AND purpose = ? AND consumed_at IS NULL')
    .bind(now, index, purpose)
    .run()
  await env.DB.prepare(
    'INSERT INTO otp_codes (id, identifier_index, purpose, code_hash, attempts, expires_at, consumed_at, created_at) VALUES (?, ?, ?, ?, 0, ?, NULL, ?)'
  )
    .bind(crypto.randomUUID(), index, purpose, codeHash, now + OTP_TTL_SECONDS, now)
    .run()
  return { code, resendIn: OTP_RESEND_SECONDS }
}

async function consumeOtp(env: Env, identifier: NormalizedIdentifier, purpose: OtpPurpose, code: string): Promise<void> {
  const index = await identifierIndex(env, identifier)
  const now = nowSeconds()
  const row = await env.DB.prepare(
    'SELECT id, code_hash, attempts, expires_at FROM otp_codes WHERE identifier_index = ? AND purpose = ? AND consumed_at IS NULL ORDER BY created_at DESC LIMIT 1'
  )
    .bind(index, purpose)
    .first<{ id: string; code_hash: string; attempts: number; expires_at: number }>()
  assert(row, 400, 'code_invalid', 'Code is invalid or expired')
  if (row!.expires_at <= now) {
    throw new ApiError(400, 'code_expired', 'Code is invalid or expired')
  }
  if (row!.attempts >= OTP_MAX_ATTEMPTS) {
    throw new ApiError(429, 'too_many_attempts', 'Too many attempts. Request a new code.')
  }
  // Claim one attempt with a conditional UPDATE. A parallel guesser cannot read the same
  // attempts value twice, so the five-attempt cap holds under concurrency.
  const claimed = await env.DB.prepare(
    'UPDATE otp_codes SET attempts = attempts + 1 WHERE id = ? AND consumed_at IS NULL AND attempts < ? AND expires_at > ?'
  )
    .bind(row!.id, OTP_MAX_ATTEMPTS, now)
    .run()
  if ((claimed.meta?.changes ?? 0) === 0) {
    throw new ApiError(429, 'too_many_attempts', 'Too many attempts. Request a new code.')
  }
  const expected = await hmacHex(env.MASTER_KEY, 'otp', `${index}:${purpose}:${code}`)
  if (!timingSafeEqual(expected, row!.code_hash)) {
    throw new ApiError(400, 'code_invalid', 'Code is invalid or expired')
  }
  // Consume once. A second request with the same correct code loses the race and is rejected
  // instead of minting another session.
  const consumed = await env.DB.prepare(
    'UPDATE otp_codes SET consumed_at = ? WHERE id = ? AND consumed_at IS NULL'
  )
    .bind(now, row!.id)
    .run()
  if ((consumed.meta?.changes ?? 0) === 0) {
    throw new ApiError(400, 'code_invalid', 'Code is invalid or expired')
  }
}

async function deliverOtp(env: Env, ctx: ExecutionContext, identifier: NormalizedIdentifier, code: string, purpose: string): Promise<void> {
  if (!env.OTP_WEBHOOK_URL) return
  // The payload carries a live OTP, so it must not travel over plain HTTP.
  const target = (() => {
    try {
      return new URL(env.OTP_WEBHOOK_URL)
    } catch {
      return null
    }
  })()
  const loopback = target?.hostname === 'localhost' || target?.hostname === '127.0.0.1'
  if (!target || (target.protocol !== 'https:' && !loopback)) {
    console.error('otp_webhook_rejected', 'OTP_WEBHOOK_URL must be https (localhost is allowed for dev)')
    return
  }
  const payload = JSON.stringify({
    kind: identifier.kind,
    identifier: identifier.value,
    code,
    purpose
  })
  ctx.waitUntil(
    fetch(env.OTP_WEBHOOK_URL, {
      method: 'POST',
      headers: { 'content-type': 'application/json' },
      body: payload
    }).catch(() => undefined)
  )
}

function planBytes(plan: PlanRow): number {
  return plan.traffic_gb * GB
}

function subscriptionLabel(mask: string): string {
  return `MO VPN ${mask}`
}

function buildSubscriptionUrl(env: Env, uuid: string, label: string): string | null {
  if (!env.VLESS_HOST) return null
  const port = env.VLESS_PORT ?? '443'
  const sni = env.VLESS_SNI ?? env.VLESS_HOST
  const wsPath = env.VLESS_WS_PATH ?? '/ws'
  const query = new URLSearchParams({
    encryption: 'none',
    security: 'tls',
    sni,
    type: 'ws',
    host: sni,
    path: wsPath
  })
  return `vless://${uuid}@${env.VLESS_HOST}:${port}?${query.toString()}#${encodeURIComponent(label)}`
}

/** Why an account may or may not use the VPN right now. */
export type EntitlementReason = 'active' | 'no_plan' | 'expired' | 'traffic_exhausted' | 'blocked'

export interface Entitlement {
  active: boolean
  reason: EntitlementReason
  expiresAt: number
  trafficExhausted: boolean
}

/**
 * Single source of truth for "may this account connect?".
 *
 * Every path that hands out a credential (the vless URI shown to the app and the client list
 * the VPN node pulls) must go through this function. Before it existed, entitlement only
 * checked the expiry date, so a plan whose traffic was used up still produced a working
 * configuration, and the node had no way to learn that a plan had lapsed.
 *
 * @param hasPlan whether the referenced plan row still exists; a dangling plan id is treated
 *   as no plan rather than as access.
 */
export function evaluateEntitlement(
  user: Pick<UserRow, 'plan_id' | 'plan_expires_at' | 'traffic_total_bytes' | 'traffic_used_bytes' | 'status'>,
  now: number,
  hasPlan: boolean = Boolean(user.plan_id)
): Entitlement {
  const expiresAt = user.plan_expires_at ?? 0
  const trafficExhausted = user.traffic_total_bytes > 0 && user.traffic_used_bytes >= user.traffic_total_bytes
  let reason: EntitlementReason
  if (!hasPlan) reason = 'no_plan'
  else if (user.status !== 'active') reason = 'blocked'
  else if (expiresAt <= now) reason = 'expired'
  else if (trafficExhausted) reason = 'traffic_exhausted'
  else reason = 'active'
  return { active: reason === 'active', reason, expiresAt, trafficExhausted }
}

async function publicUser(env: Env, user: UserRow): Promise<Record<string, unknown>> {
  let plan: PlanRow | null = null
  if (user.plan_id) {
    plan = await env.DB.prepare('SELECT * FROM plans WHERE id = ?').bind(user.plan_id).first<PlanRow>()
  }
  const uuid = user.subscription_uuid_enc
    ? await decryptAtRest(env.MASTER_KEY, user.subscription_uuid_enc, 'subscription_uuid')
    : null
  const entitlement = evaluateEntitlement(user, nowSeconds(), Boolean(plan))

  // A link pasted by the owner after reviewing a receipt is preferred over the generated
  // vless URI. It is only read while the account is entitled, so a lapsed user never sees it.
  let subscriptionUrl: string | null = null
  if (entitlement.active) {
    const approved = await env.DB.prepare(
      `SELECT subscription_url_enc FROM orders
       WHERE user_id = ? AND status = 'paid' AND subscription_url_enc IS NOT NULL
       ORDER BY paid_at DESC, created_at DESC LIMIT 1`
    )
      .bind(user.id)
      .first<{ subscription_url_enc: string }>()
    const manual = approved
      ? await decryptAtRest(env.MASTER_KEY, approved.subscription_url_enc, 'subscription_url')
      : null
    subscriptionUrl = manual ?? (uuid ? buildSubscriptionUrl(env, uuid, subscriptionLabel(user.identifier_mask)) : null)
  }

  // The latest order that still needs something from the user, so the home screen can offer
  // "continue payment" after an app restart instead of losing the order.
  const openOrder = await env.DB.prepare(
    `SELECT o.*, p.name AS plan_name FROM orders o LEFT JOIN plans p ON p.id = o.plan_id
     WHERE o.user_id = ? AND o.status IN ('pending', 'awaiting_review', 'rejected')
     ORDER BY o.created_at DESC LIMIT 1`
  )
    .bind(user.id)
    .first<OrderWithPlan>()

  return {
    id: user.id,
    identifierMasked: user.identifier_mask,
    kind: user.identifier_kind,
    status: user.status,
    createdAt: user.created_at,
    plan: plan
      ? {
          id: plan.id,
          name: plan.name,
          expiresAt: entitlement.expiresAt,
          trafficTotalBytes: user.traffic_total_bytes,
          trafficUsedBytes: user.traffic_used_bytes,
          active: entitlement.active,
          reason: entitlement.reason
        }
      : null,
    subscriptionUrl,
    openOrder: openOrder ? orderJson(openOrder) : null,
    support: {
      telegram: env.SUPPORT_TELEGRAM ?? null,
      email: env.SUPPORT_EMAIL ?? null
    }
  }
}

/** Replaces the vless UUID so every configuration that was already handed out stops working. */
async function rotateSubscriptionUuid(env: Env, userId: string): Promise<boolean> {
  const uuidEnc = await encryptAtRest(env.MASTER_KEY, crypto.randomUUID(), 'subscription_uuid')
  const result = await env.DB.prepare('UPDATE users SET subscription_uuid_enc = ?, updated_at = ? WHERE id = ?')
    .bind(uuidEnc, nowSeconds(), userId)
    .run()
  return (result.meta?.changes ?? 0) > 0
}

function validatePassword(password: string): void {
  assert(password.length >= 8, 400, 'weak_password', 'Password must be at least 8 characters')
  assert(password.length <= 128, 400, 'weak_password', 'Password is too long')
  assert(/[^\d]/.test(password), 400, 'weak_password', 'Password cannot be only digits')
}

async function createUser(
  env: Env,
  identifier: NormalizedIdentifier,
  passwordHash: string | null
): Promise<UserRow> {
  const now = nowSeconds()
  const id = crypto.randomUUID()
  const identifierEnc = await encryptAtRest(env.MASTER_KEY, identifier.value, 'identifier')
  const uuidEnc = await encryptAtRest(env.MASTER_KEY, crypto.randomUUID(), 'subscription_uuid')
  await env.DB.prepare(
    `INSERT INTO users (
      id, identifier_index, identifier_enc, identifier_kind, identifier_mask, password_hash,
      subscription_uuid_enc, plan_id, plan_expires_at, traffic_total_bytes, traffic_used_bytes,
      status, created_at, updated_at
    ) VALUES (?, ?, ?, ?, ?, ?, ?, NULL, NULL, 0, 0, 'active', ?, ?)`
  )
    .bind(
      id,
      await identifierIndex(env, identifier),
      identifierEnc,
      identifier.kind,
      maskIdentifier(identifier),
      passwordHash,
      uuidEnc,
      now,
      now
    )
    .run()
  const created = await loadUserById(env.DB, id)
  assert(created, 500, 'server_error', 'Could not create the account')
  return created!
}

async function fulfillOrder(env: Env, orderId: string): Promise<{ alreadyPaid: boolean }> {
  const order = await env.DB.prepare('SELECT * FROM orders WHERE id = ?').bind(orderId).first<OrderRow>()
  assert(order, 404, 'not_found', 'Order not found')
  if (order!.status === 'paid') return { alreadyPaid: true }
  assert(
    order!.status === 'pending' || order!.status === 'awaiting_review',
    409,
    'order_not_pending',
    'Order is not waiting for payment'
  )

  const plan = await env.DB.prepare('SELECT * FROM plans WHERE id = ?').bind(order!.plan_id).first<PlanRow>()
  assert(plan, 409, 'plan_missing', 'Plan no longer exists')

  const now = nowSeconds()
  const user = await loadUserById(env.DB, order!.user_id)
  assert(user, 404, 'not_found', 'User not found')
  const base = Math.max(now, user!.plan_expires_at ?? 0)
  const expiresAt = base + plan!.duration_days * 24 * 60 * 60

  const updated = await env.DB.prepare(
    `UPDATE orders SET status = 'paid', paid_at = ?,
       reviewed_at = COALESCE(reviewed_at, ?), review_note = NULL
     WHERE id = ? AND status IN ('pending', 'awaiting_review')`
  )
    .bind(now, now, orderId)
    .run()
  if ((updated.meta?.changes ?? 0) === 0) return { alreadyPaid: true }

  await env.DB.prepare(
    `UPDATE users SET plan_id = ?, plan_expires_at = ?, traffic_total_bytes = ?, traffic_used_bytes = 0, updated_at = ? WHERE id = ?`
  )
    .bind(plan!.id, expiresAt, planBytes(plan!), now, user!.id)
    .run()
  return { alreadyPaid: false }
}

// ---------------------------------------------------------------- routes

route('GET', '/api/v1/health', async () => json({ ok: true, time: nowSeconds() }))

route('GET', '/api/v1/plans', async (_request, env) => {
  const { results } = await env.DB.prepare(
    'SELECT id, name, duration_days, traffic_gb, price, currency, popular FROM plans WHERE active = 1 ORDER BY sort ASC'
  ).all<PlanRow>()
  return json({
    plans: (results ?? []).map((plan) => ({
      id: plan.id,
      name: plan.name,
      durationDays: plan.duration_days,
      trafficGb: plan.traffic_gb,
      price: plan.price,
      currency: plan.currency,
      popular: Boolean(plan.popular)
    }))
  })
})

route('POST', '/api/v1/auth/otp/request', async (request, env, ctx) => {
  const body = await readJson(request)
  const identifier = normalizeIdentifier(requireString(body, 'identifier'))
  const purpose: OtpPurpose = body.purpose === 'register' ? 'register' : body.purpose === 'reset' ? 'reset' : 'login'

  // Per-identifier and per-IP caps: rotating identifiers must not multiply the OTP budget.
  const limit = await hitRateLimit(env, `otp:${identifier.kind}:${identifier.value}`, 3, 10 * 60)
  if (!limit.allowed) {
    throw new ApiError(429, 'rate_limited', `Too many requests. Try again in ${limit.retryAfterSeconds} seconds.`)
  }
  const ipLimit = await hitRateLimit(env, `otp:ip:${clientIp(request)}`, 60, 10 * 60)
  if (!ipLimit.allowed) {
    throw new ApiError(429, 'rate_limited', `Too many requests. Try again in ${ipLimit.retryAfterSeconds} seconds.`)
  }

  const existing = await findUserByIdentifier(env, identifier)
  assert(
    purpose === 'register' ? !existing : Boolean(existing),
    409,
    purpose === 'register' ? 'already_registered' : 'account_not_found',
    purpose === 'register' ? 'This email or phone is already registered' : 'No account uses this email or phone'
  )

  const { code, resendIn } = await issueOtp(env, identifier, purpose)
  await deliverOtp(env, ctx, identifier, code, purpose)
  const response: Record<string, unknown> = { ok: true, resendIn }
  // Only echo a code when both the deployment and the requesting host are local.
  if (env.DEV_MODE === '1' && isLocalRequest(request)) response.devCode = code
  return json(response)
})

route('POST', '/api/v1/auth/register', async (request, env) => {
  const body = await readJson(request)
  const identifier = normalizeIdentifier(requireString(body, 'identifier'))
  const code = requireString(body, 'code', 12)
  const password = requireString(body, 'password', 128)
  validatePassword(password)

  const ipLimit = await hitRateLimit(env, `register:${clientIp(request)}`, 10, 60 * 60)
  if (!ipLimit.allowed) throw new ApiError(429, 'rate_limited', 'Too many registrations. Try again later.')

  const existing = await findUserByIdentifier(env, identifier)
  assert(!existing, 409, 'already_registered', 'This email or phone is already registered')

  await consumeOtp(env, identifier, 'register', code)
  const user = await createUser(env, identifier, await hashPassword(env.MASTER_KEY, password))
  const session = await createSession(env, user.id, request)
  return json({ token: session.token, expiresAt: session.expiresAt, user: await publicUser(env, user) })
})

route('POST', '/api/v1/auth/login', async (request, env) => {
  const body = await readJson(request)
  const identifier = normalizeIdentifier(requireString(body, 'identifier'))
  const password = requireString(body, 'password', 128)

  const limit = await hitRateLimit(env, `login:${identifier.kind}:${identifier.value}`, 10, 15 * 60)
  if (!limit.allowed) throw new ApiError(429, 'rate_limited', `Too many attempts. Try again in ${limit.retryAfterSeconds} seconds.`)
  // A per-IP cap stops password spraying across many identifiers from one host.
  const ipLimit = await hitRateLimit(env, `login:ip:${clientIp(request)}`, 120, 15 * 60)
  if (!ipLimit.allowed) throw new ApiError(429, 'rate_limited', `Too many attempts. Try again in ${ipLimit.retryAfterSeconds} seconds.`)

  const user = await findUserByIdentifier(env, identifier)
  // Verify against a real hash even when the account is unknown, so the PBKDF2 cost (and the
  // response time) is the same and cannot be used to enumerate registered identifiers.
  const passwordHash = user?.password_hash ?? (await timingEqualizerHash(env.MASTER_KEY))
  const passwordOk = await verifyPassword(env.MASTER_KEY, password, passwordHash)
  const valid = passwordOk && Boolean(user?.password_hash)
  assert(valid, 401, 'invalid_credentials', 'Email/phone or password is incorrect')
  if (passwordNeedsRehash(passwordHash)) {
    // A first-release hash had no pepper; store the current format on the first good sign-in.
    await env.DB.prepare('UPDATE users SET password_hash = ?, updated_at = ? WHERE id = ?')
      .bind(await hashPassword(env.MASTER_KEY, password), nowSeconds(), user!.id)
      .run()
  }
  assert(user!.status === 'active', 403, 'account_blocked', 'Account is not active')

  const session = await createSession(env, user!.id, request)
  return json({ token: session.token, expiresAt: session.expiresAt, user: await publicUser(env, user!) })
})

route('POST', '/api/v1/auth/login/otp', async (request, env) => {
  const body = await readJson(request)
  const identifier = normalizeIdentifier(requireString(body, 'identifier'))
  const code = requireString(body, 'code', 12)

  const limit = await hitRateLimit(env, `otp-verify:${identifier.kind}:${identifier.value}`, 10, 15 * 60)
  if (!limit.allowed) throw new ApiError(429, 'rate_limited', `Too many attempts. Try again in ${limit.retryAfterSeconds} seconds.`)
  const ipLimit = await hitRateLimit(env, `otp-verify:ip:${clientIp(request)}`, 40, 15 * 60)
  if (!ipLimit.allowed) throw new ApiError(429, 'rate_limited', `Too many attempts. Try again in ${ipLimit.retryAfterSeconds} seconds.`)

  const user = await findUserByIdentifier(env, identifier)
  assert(user, 401, 'invalid_credentials', 'Code is invalid or expired')
  assert(user!.status === 'active', 403, 'account_blocked', 'Account is not active')

  await consumeOtp(env, identifier, 'login', code)
  const session = await createSession(env, user!.id, request)
  return json({ token: session.token, expiresAt: session.expiresAt, user: await publicUser(env, user!) })
})

/**
 * Completes the forgot-password flow: an OTP code issued with purpose "reset" is consumed, the
 * password is replaced and every existing session is revoked before a fresh one is issued.
 */
route('POST', '/api/v1/auth/password/reset', async (request, env) => {
  const body = await readJson(request)
  const identifier = normalizeIdentifier(requireString(body, 'identifier'))
  const code = requireString(body, 'code', 12)
  const password = requireString(body, 'password', 128)
  validatePassword(password)

  const limit = await hitRateLimit(env, `reset:${identifier.kind}:${identifier.value}`, 5, 15 * 60)
  if (!limit.allowed) throw new ApiError(429, 'rate_limited', `Too many attempts. Try again in ${limit.retryAfterSeconds} seconds.`)

  const user = await findUserByIdentifier(env, identifier)
  assert(user, 401, 'invalid_credentials', 'Code is invalid or expired')
  assert(user!.status === 'active', 403, 'account_blocked', 'Account is not active')

  await consumeOtp(env, identifier, 'reset', code)
  await env.DB.prepare('UPDATE users SET password_hash = ?, updated_at = ? WHERE id = ?')
    .bind(await hashPassword(env.MASTER_KEY, password), nowSeconds(), user!.id)
    .run()
  // A password change invalidates every device that held the old credentials.
  await env.DB.prepare('DELETE FROM sessions WHERE user_id = ?').bind(user!.id).run()
  const session = await createSession(env, user!.id, request)
  return json({ token: session.token, expiresAt: session.expiresAt, user: await publicUser(env, user!) })
})

route('POST', '/api/v1/auth/logout', async (request, env) => {
  const token = bearerToken(request)
  if (token) {
    await env.DB.prepare('DELETE FROM sessions WHERE token_hash = ?')
      .bind(await sessionTokenHash(env.MASTER_KEY, token))
      .run()
  }
  return json({ ok: true })
})

route('GET', '/api/v1/me', async (request, env) => {
  const { user } = await requireUser(env, request)
  return json({ user: await publicUser(env, user) })
})

/** Card owner details and the notes the app shows before revealing the card number. */
route('GET', '/api/v1/payment/info', async (request, env) => {
  const { userId } = await requireUser(env, request)
  const limit = await hitRateLimit(env, `payment-info:${userId}`, 60, 60)
  if (!limit.allowed) {
    throw new ApiError(429, 'rate_limited', `Too many requests. Try again in ${limit.retryAfterSeconds} seconds.`)
  }
  const number = paymentCardNumber(env)
  assert(number, 503, 'payment_unavailable', 'Card-to-card payment is not configured')
  return json({
    payment: {
      available: true,
      card: {
        number,
        holder: env.PAYMENT_CARD_HOLDER ?? null,
        bank: env.PAYMENT_CARD_BANK ?? null
      },
      notes: parsePaymentNotes(env.PAYMENT_NOTES)
    }
  })
})

route('GET', '/api/v1/orders', async (request, env) => {
  const { userId } = await requireUser(env, request)
  const limit = await hitRateLimit(env, `order-list:${userId}`, 120, 60)
  if (!limit.allowed) {
    throw new ApiError(429, 'rate_limited', `Too many requests. Try again in ${limit.retryAfterSeconds} seconds.`)
  }
  const { results } = await env.DB.prepare(
    `SELECT o.*, p.name AS plan_name FROM orders o LEFT JOIN plans p ON p.id = o.plan_id
     WHERE o.user_id = ? ORDER BY o.created_at DESC LIMIT 20`
  )
    .bind(userId)
    .all<OrderWithPlan>()
  return json({ orders: (results ?? []).map(orderJson) })
})

route('GET', '/api/v1/orders/:id', async (request, env, _ctx, params) => {
  const { userId } = await requireUser(env, request)
  const limit = await hitRateLimit(env, `order-status:${userId}`, 120, 60)
  if (!limit.allowed) {
    throw new ApiError(429, 'rate_limited', `Too many requests. Try again in ${limit.retryAfterSeconds} seconds.`)
  }
  const order = await loadOrderForUser(env.DB, params[0], userId)
  assert(order, 404, 'order_not_found', 'Order not found')
  return json({ order: orderJson(order!) })
})

route('POST', '/api/v1/orders', async (request, env) => {
  const { userId } = await requireUser(env, request)
  const body = await readJson(request)
  const planId = requireString(body, 'plan_id', 64)

  const limit = await hitRateLimit(env, `order:${userId}`, 10, 60 * 60)
  if (!limit.allowed) throw new ApiError(429, 'rate_limited', 'Too many orders. Try again later.')

  const plan = await env.DB.prepare('SELECT * FROM plans WHERE id = ? AND active = 1').bind(planId).first<PlanRow>()
  assert(plan, 404, 'plan_not_found', 'Plan not found')

  const id = crypto.randomUUID()
  const now = nowSeconds()
  const paymentUrl = env.PAYMENT_URL_TEMPLATE
    ? env.PAYMENT_URL_TEMPLATE.replace('{order}', encodeURIComponent(id)).replace('{amount}', String(plan!.price))
    : null
  await env.DB.prepare(
    'INSERT INTO orders (id, user_id, plan_id, amount, currency, status, payment_url, created_at, paid_at) VALUES (?, ?, ?, ?, ?, ?, ?, ?, NULL)'
  )
    .bind(id, userId, plan!.id, plan!.price, plan!.currency, 'pending', paymentUrl, now)
    .run()

  return json({
    order: orderJson({
      id,
      user_id: userId,
      plan_id: plan!.id,
      plan_name: plan!.name,
      amount: plan!.price,
      currency: plan!.currency,
      status: 'pending',
      payment_url: paymentUrl,
      receipt_key: null,
      receipt_mime: null,
      review_note: null,
      reviewed_at: null,
      subscription_url_enc: null,
      fulfill_token: null,
      created_at: now,
      paid_at: null
    })
  })
})

/**
 * Receives the transfer receipt as raw image bytes.
 *
 * The bytes are sniffed before they are stored, capped at [MAX_RECEIPT_BYTES], and written to a
 * random key under the owner's id. The client cannot choose the key, the content type, or the
 * order owner, so a receipt cannot overwrite another object or be served as HTML.
 */
route('POST', '/api/v1/orders/:id/receipt', async (request, env, ctx, params) => {
  const { userId } = await requireUser(env, request)
  const limit = await hitRateLimit(env, `receipt:${userId}`, 10, 60 * 60)
  if (!limit.allowed) throw new ApiError(429, 'rate_limited', 'Too many receipts. Try again later.')
  const ipLimit = await hitRateLimit(env, `receipt:ip:${clientIp(request)}`, 30, 60 * 60)
  if (!ipLimit.allowed) throw new ApiError(429, 'rate_limited', 'Too many receipts. Try again later.')

  const order = await loadOrderForUser(env.DB, params[0], userId)
  assert(order, 404, 'order_not_found', 'Order not found')
  assert(
    order!.status === 'pending' || order!.status === 'awaiting_review' || order!.status === 'rejected',
    409,
    'order_not_reviewable',
    'Order is already closed'
  )

  const bucket = env.RECEIPTS
  assert(bucket, 503, 'receipts_unavailable', 'Receipt storage is not configured')

  const declaredType = (request.headers.get('content-type') ?? '').split(';')[0].trim().toLowerCase()
  assert(declaredType.startsWith('image/'), 415, 'unsupported_media_type', 'Receipt must be an image')
  const declaredLength = Number.parseInt(request.headers.get('content-length') ?? '', 10)
  assert(
    !Number.isFinite(declaredLength) || declaredLength <= MAX_RECEIPT_BYTES,
    413,
    'payload_too_large',
    'Receipt is too large'
  )

  const buffer = await request.arrayBuffer()
  assert(buffer.byteLength > 0, 400, 'invalid_field', 'Receipt is empty')
  assert(buffer.byteLength <= MAX_RECEIPT_BYTES, 413, 'payload_too_large', 'Receipt is too large')
  const bytes = new Uint8Array(buffer)
  const image = sniffImage(bytes)
  assert(image, 415, 'unsupported_media_type', 'Receipt must be a JPG, PNG or WebP image')

  const key = `receipts/${userId}/${order!.id}/${crypto.randomUUID()}.${image!.ext}`
  await bucket!.put(key, bytes, {
    httpMetadata: {
      contentType: image!.mime,
      contentDisposition: 'inline',
      cacheControl: 'private, no-store'
    }
  })

  const now = nowSeconds()
  const updated = await env.DB.prepare(
    `UPDATE orders SET receipt_key = ?, receipt_mime = ?, status = 'awaiting_review',
       review_note = NULL, reviewed_at = NULL
     WHERE id = ? AND user_id = ? AND status IN ('pending', 'awaiting_review', 'rejected')`
  )
    .bind(key, image!.mime, order!.id, userId)
    .run()

  if ((updated.meta?.changes ?? 0) === 0) {
    ctx.waitUntil(bucket!.delete(key).catch(() => undefined))
    throw new ApiError(409, 'order_not_reviewable', 'Order is already closed')
  }
  if (order!.receipt_key && order!.receipt_key !== key) {
    // Replacing a rejected or blurry receipt must not leave the old object behind.
    ctx.waitUntil(bucket!.delete(order!.receipt_key).catch(() => undefined))
  }

  return json({
    order: orderJson({
      ...order!,
      receipt_key: key,
      receipt_mime: image!.mime,
      status: 'awaiting_review',
      review_note: null,
      reviewed_at: null
    })
  })
})

// ---------------------------------------------------------------- machine sync (VPN node)

/**
 * Entitled client list for the VPN node.
 *
 * The node polls this on a timer and replaces the `clients` array of its vless inbound with
 * the entries where `active` is true. That is what actually revokes access: the account API
 * alone cannot stop a client whose UUID a server still accepts.
 *
 * Paging uses the primary key as the cursor so a long list can be read without `OFFSET`
 * rescans and without skipping rows that are written between two pages.
 */
route('GET', '/api/v1/internal/subscriptions', async (request, env) => {
  await requireSync(request, env)
  const url = new URL(request.url)
  const requested = Number.parseInt(url.searchParams.get('limit') ?? '', 10)
  const limit = Number.isFinite(requested) ? Math.min(SYNC_PAGE_MAX, Math.max(1, requested)) : SYNC_PAGE_DEFAULT
  const cursor = url.searchParams.get('cursor') ?? ''
  assert(cursor.length <= 64, 400, 'invalid_field', 'cursor is too long')

  const { results } = await env.DB.prepare(
    `SELECT u.id, u.subscription_uuid_enc, u.plan_id, u.plan_expires_at, u.traffic_total_bytes,
            u.traffic_used_bytes, u.status, p.id AS plan_found
     FROM users u LEFT JOIN plans p ON p.id = u.plan_id
     WHERE u.id > ? ORDER BY u.id ASC LIMIT ?`
  )
    .bind(cursor, limit + 1)
    .all<{
      id: string
      subscription_uuid_enc: string | null
      plan_id: string | null
      plan_expires_at: number | null
      traffic_total_bytes: number
      traffic_used_bytes: number
      status: string
      plan_found: string | null
    }>()

  const rows = results ?? []
  const page = rows.slice(0, limit)
  const now = nowSeconds()
  const subscriptions = []
  for (const row of page) {
    const uuid = row.subscription_uuid_enc
      ? await decryptAtRest(env.MASTER_KEY, row.subscription_uuid_enc, 'subscription_uuid')
      : null
    if (!uuid) continue
    const entitlement = evaluateEntitlement(row, now, Boolean(row.plan_found))
    subscriptions.push({
      userId: row.id,
      uuid,
      active: entitlement.active,
      reason: entitlement.reason,
      planId: row.plan_id,
      expiresAt: entitlement.expiresAt,
      trafficTotalBytes: row.traffic_total_bytes,
      trafficUsedBytes: row.traffic_used_bytes,
      status: row.status
    })
  }
  return json({
    subscriptions,
    nextCursor: rows.length > limit ? page[page.length - 1]?.id ?? null : null
  })
})

/**
 * Traffic accounting from the node. The node reports the bytes it metered for each user id
 * it received from the list above, and this route adds them to the stored counter. Once the
 * total is reached, `evaluateEntitlement` stops issuing the credential.
 */
route('POST', '/api/v1/internal/usage', async (request, env) => {
  await requireSync(request, env)
  const body = await readJson(request)
  const entries = body.entries
  assert(Array.isArray(entries), 400, 'invalid_field', 'entries must be an array')
  assert(entries.length > 0, 400, 'invalid_field', 'entries must not be empty')
  assert(entries.length <= USAGE_ENTRIES_MAX, 400, 'invalid_field', 'Too many entries in one report')

  // Duplicate ids are summed instead of overwritten, so a batch can safely contain several
  // samples for the same account.
  const totals = new Map<string, number>()
  for (const raw of entries) {
    assert(raw !== null && typeof raw === 'object' && !Array.isArray(raw), 400, 'invalid_field', 'Each entry must be an object')
    const entry = raw as Record<string, unknown>
    const userId = entry.user_id ?? entry.userId
    assert(
      typeof userId === 'string' && /^[A-Za-z0-9_-]{8,64}$/.test(userId),
      400,
      'invalid_field',
      'user_id is invalid'
    )
    const bytes = Number(entry.bytes)
    assert(
      Number.isSafeInteger(bytes) && bytes >= 0 && bytes <= USAGE_BYTES_MAX,
      400,
      'invalid_field',
      'bytes must be a non-negative integer'
    )
    const previous = totals.get(userId) ?? 0
    const next = previous + bytes
    assert(Number.isSafeInteger(next) && next <= USAGE_BYTES_MAX, 400, 'invalid_field', 'bytes is too large')
    totals.set(userId, next)
  }

  const now = nowSeconds()
  const statements = [...totals].map(([userId, bytes]) =>
    env.DB.prepare('UPDATE users SET traffic_used_bytes = traffic_used_bytes + ?, updated_at = ? WHERE id = ?').bind(
      bytes,
      now,
      userId
    )
  )
  const applied = (await env.DB.batch(statements)) as Array<{ meta?: { changes?: number } }>
  const updated = applied.reduce((sum, result) => sum + (result?.meta?.changes ?? 0), 0)
  return json({ ok: true, updated })
})

// ---------------------------------------------------------------- admin

/** The owner's panel. It is a static shell; every request it makes carries the admin token. */
route('GET', '/admin', async () => html(ADMIN_PANEL_HTML))

/** Opening the bare Worker URL in a browser lands on the owner panel, not on a JSON 404. */
route('GET', '/', async (request) => Response.redirect(new URL('/admin', request.url).toString(), 302))

route('GET', '/api/v1/admin/users', async (request, env) => {
  await requireAdmin(request, env)
  const limit = Math.min(100, Math.max(1, Number.parseInt(new URL(request.url).searchParams.get('limit') ?? '50', 10) || 50))
  const { results } = await env.DB.prepare(
    `SELECT id, identifier_mask, identifier_kind, plan_id, plan_expires_at, traffic_total_bytes,
            traffic_used_bytes, status, created_at
     FROM users ORDER BY created_at DESC LIMIT ?`
  )
    .bind(limit)
    .all<Record<string, unknown>>()
  return json({ users: results ?? [] })
})

route('GET', '/api/v1/admin/orders', async (request, env) => {
  await requireAdmin(request, env)
  const status = new URL(request.url).searchParams.get('status') ?? 'awaiting_review'
  assert(/^[a-z_]{3,20}$/.test(status), 400, 'invalid_field', 'Unknown order status')
  const { results } = await env.DB.prepare(
    `SELECT o.*, p.name AS plan_name, u.identifier_mask AS user_mask
     FROM orders o LEFT JOIN plans p ON p.id = o.plan_id LEFT JOIN users u ON u.id = o.user_id
     WHERE o.status = ? ORDER BY o.created_at DESC LIMIT 100`
  )
    .bind(status)
    .all<OrderWithPlan & { user_mask: string | null }>()
  return json({
    orders: (results ?? []).map((order) => ({
      ...orderJson(order),
      userMasked: order.user_mask ?? null
    }))
  })
})

/**
 * Streams one receipt to the panel. The response is private, non-cacheable and cannot be
 * interpreted as anything but the sniffed image type, even if the stored bytes were swapped.
 */
route('GET', '/api/v1/admin/orders/:id/receipt', async (request, env, _ctx, params) => {
  await requireAdmin(request, env)
  const bucket = env.RECEIPTS
  assert(bucket, 503, 'receipts_unavailable', 'Receipt storage is not configured')
  const order = await env.DB.prepare('SELECT id, receipt_key, receipt_mime FROM orders WHERE id = ?')
    .bind(params[0])
    .first<{ id: string; receipt_key: string | null; receipt_mime: string | null }>()
  assert(order && order.receipt_key, 404, 'not_found', 'Receipt not found')
  const object = await bucket!.get(order!.receipt_key!)
  assert(object, 404, 'not_found', 'Receipt not found')
  const mime =
    order!.receipt_mime === 'image/png' ? 'image/png' : order!.receipt_mime === 'image/webp' ? 'image/webp' : 'image/jpeg'
  const ext = mime === 'image/png' ? 'png' : mime === 'image/webp' ? 'webp' : 'jpg'
  const headers = new Headers({
    'content-type': mime,
    'cache-control': 'private, no-store',
    'x-content-type-options': 'nosniff',
    'content-security-policy': "default-src 'none'",
    'content-disposition': `inline; filename="receipt.${ext}"`
  })
  return new Response(object!.body, { headers })
})

/**
 * Confirms one payment: stores the owner-pasted subscription link, marks the order paid and
 * extends the plan in one atomic batch.
 *
 * The plan update is guarded by a one-shot `fulfill_token`, so a duplicate tap cannot extend the
 * plan twice and an order that is no longer awaiting review cannot grant access.
 */
route('POST', '/api/v1/admin/orders/:id/approve', async (request, env, _ctx, params) => {
  await requireAdmin(request, env)
  const body = await readJson(request)
  const subscriptionUrl = validateSubscriptionLink(requireString(body, 'subscription_url', SUBSCRIPTION_LINK_MAX))
  const note = optionalString(body, 'note', PAYMENT_NOTE_MAX_CHARS)

  const order = await env.DB.prepare(
    `SELECT o.*, p.name AS plan_name FROM orders o LEFT JOIN plans p ON p.id = o.plan_id WHERE o.id = ?`
  )
    .bind(params[0])
    .first<OrderWithPlan>()
  assert(order, 404, 'not_found', 'Order not found')
  assert(order!.status === 'awaiting_review', 409, 'order_not_reviewable', 'Order is not waiting for review')

  const plan = await env.DB.prepare('SELECT * FROM plans WHERE id = ?').bind(order!.plan_id).first<PlanRow>()
  assert(plan, 409, 'plan_missing', 'Plan no longer exists')
  const user = await loadUserById(env.DB, order!.user_id)
  assert(user, 404, 'not_found', 'User not found')

  const now = nowSeconds()
  const token = crypto.randomUUID()
  const base = Math.max(now, user!.plan_expires_at ?? 0)
  const expiresAt = base + plan!.duration_days * 24 * 60 * 60
  const sealed = await encryptAtRest(env.MASTER_KEY, subscriptionUrl, 'subscription_url')

  const applied = (await env.DB.batch([
    env.DB.prepare(
      `UPDATE orders SET status = 'paid', paid_at = ?, reviewed_at = ?, review_note = ?,
         subscription_url_enc = ?, fulfill_token = ?
       WHERE id = ? AND status = 'awaiting_review'`
    ).bind(now, now, note, sealed, token, order!.id),
    env.DB.prepare(
      `UPDATE users SET plan_id = ?, plan_expires_at = ?, traffic_total_bytes = ?,
         traffic_used_bytes = 0, updated_at = ?
       WHERE id = ? AND EXISTS (SELECT 1 FROM orders WHERE id = ? AND fulfill_token = ?)`
    ).bind(plan!.id, expiresAt, planBytes(plan!), now, user!.id, order!.id, token)
  ])) as Array<{ meta?: { changes?: number } }>

  assert(
    (applied[0]?.meta?.changes ?? 0) > 0,
    409,
    'order_not_reviewable',
    'Order is no longer waiting for review'
  )
  return json({ ok: true })
})

/** Rejects a receipt, keeps it for audit, and shows [note] to the user so they can retry. */
route('POST', '/api/v1/admin/orders/:id/reject', async (request, env, _ctx, params) => {
  await requireAdmin(request, env)
  const body = await readJson(request)
  const note = requireString(body, 'note', PAYMENT_NOTE_MAX_CHARS)
  const result = await env.DB.prepare(
    `UPDATE orders SET status = 'rejected', review_note = ?, reviewed_at = ?
     WHERE id = ? AND status = 'awaiting_review'`
  )
    .bind(note, nowSeconds(), params[0])
    .run()
  assert((result.meta?.changes ?? 0) > 0, 409, 'order_not_reviewable', 'Order is not waiting for review')
  return json({ ok: true })
})

route('POST', '/api/v1/admin/orders/:id/paid', async (request, env, _ctx, params) => {
  await requireAdmin(request, env)
  const result = await fulfillOrder(env, params[0])
  return json({ ok: true, ...result })
})

route('POST', '/api/v1/admin/users/:id/plan', async (request, env, _ctx, params) => {
  await requireAdmin(request, env)
  const body = await readJson(request)
  const planId = requireString(body, 'plan_id', 64)
  const plan = await env.DB.prepare('SELECT * FROM plans WHERE id = ?').bind(planId).first<PlanRow>()
  assert(plan, 404, 'plan_not_found', 'Plan not found')
  const user = await loadUserById(env.DB, params[0])
  assert(user, 404, 'not_found', 'User not found')
  const now = nowSeconds()
  const base = Math.max(now, user!.plan_expires_at ?? 0)
  await env.DB.prepare(
    'UPDATE users SET plan_id = ?, plan_expires_at = ?, traffic_total_bytes = ?, traffic_used_bytes = 0, updated_at = ? WHERE id = ?'
  )
    .bind(plan!.id, base + plan!.duration_days * 24 * 60 * 60, planBytes(plan!), now, user!.id)
    .run()
  return json({ ok: true })
})

route('POST', '/api/v1/admin/users/:id/traffic', async (request, env, _ctx, params) => {
  await requireAdmin(request, env)
  const body = await readJson(request)
  const used = Number(body.used_bytes)
  assert(Number.isFinite(used) && used >= 0, 400, 'invalid_field', 'used_bytes must be a positive number')
  const result = await env.DB.prepare('UPDATE users SET traffic_used_bytes = ?, updated_at = ? WHERE id = ?')
    .bind(Math.floor(used), nowSeconds(), params[0])
    .run()
  assert((result.meta?.changes ?? 0) > 0, 404, 'not_found', 'User not found')
  return json({ ok: true })
})

route('POST', '/api/v1/admin/users/:id/status', async (request, env, _ctx, params) => {
  await requireAdmin(request, env)
  const body = await readJson(request)
  const status = body.status === 'blocked' ? 'blocked' : 'active'
  const result = await env.DB.prepare('UPDATE users SET status = ?, updated_at = ? WHERE id = ?')
    .bind(status, nowSeconds(), params[0])
    .run()
  assert((result.meta?.changes ?? 0) > 0, 404, 'not_found', 'User not found')
  // Blocking must also invalidate the credential that is already installed on the device,
  // otherwise the node keeps accepting a UUID that the account API considers blocked.
  if (status === 'blocked') await rotateSubscriptionUuid(env, params[0])
  return json({ ok: true, status })
})

/**
 * Rotates the vless UUID of one account. Use it when a configuration leaked or when a shared
 * account has to be cut off: the node drops the old UUID on its next sync and the app fetches
 * the replacement from `/me`.
 */
route('POST', '/api/v1/admin/users/:id/revoke', async (request, env, _ctx, params) => {
  await requireAdmin(request, env)
  const rotated = await rotateSubscriptionUuid(env, params[0])
  assert(rotated, 404, 'not_found', 'User not found')
  return json({ ok: true })
})

/** Exposed for tests that exercise the identifier masking without the Worker runtime. */
export const __test = { maskIdentifier, normalizeIdentifier, validatePassword, evaluateEntitlement }
