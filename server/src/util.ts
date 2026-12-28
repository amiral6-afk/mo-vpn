import type { Env, RateLimit } from './types.ts'
import { hmacHex, timingSafeEqual } from './crypto.ts'

export class ApiError extends Error {
  readonly status: number
  readonly code: string

  constructor(status: number, code: string, message: string) {
    super(message)
    this.name = 'ApiError'
    this.status = status
    this.code = code
  }
}

export function assert(condition: unknown, status: number, code: string, message: string): asserts condition {
  if (!condition) throw new ApiError(status, code, message)
}

export function json(data: unknown, init: ResponseInit = {}): Response {
  const headers = new Headers(init.headers)
  headers.set('content-type', 'application/json; charset=utf-8')
  headers.set('cache-control', 'no-store')
  headers.set('x-content-type-options', 'nosniff')
  // Browsers ignore HSTS on plain HTTP; it only takes effect over TLS, so it is safe to
  // send unconditionally and protects the https deployment from downgrade.
  headers.set('strict-transport-security', 'max-age=31536000; includeSubDomains')
  headers.set('x-frame-options', 'DENY')
  headers.set('referrer-policy', 'no-referrer')
  headers.set('cross-origin-resource-policy', 'same-origin')
  headers.set('permissions-policy', '()')
  return new Response(JSON.stringify(data), { ...init, headers })
}

export function errorResponse(error: ApiError): Response {
  return json({ error: { code: error.code, message: error.message } }, { status: error.status })
}

/** Static HTML response with a policy that forbids external scripts, frames and form posts. */
export function html(body: string): Response {
  const headers = new Headers()
  headers.set('content-type', 'text/html; charset=utf-8')
  headers.set('cache-control', 'no-store')
  headers.set('x-content-type-options', 'nosniff')
  headers.set('x-frame-options', 'DENY')
  headers.set('referrer-policy', 'no-referrer')
  headers.set(
    'content-security-policy',
    "default-src 'none'; script-src 'unsafe-inline'; style-src 'unsafe-inline'; img-src blob:; connect-src 'self'; base-uri 'none'; form-action 'none'; frame-ancestors 'none'"
  )
  return new Response(body, { headers })
}

export function applyCors(response: Response, request: Request, env: Env): Response {
  const allowed = (env.APP_ORIGINS ?? '')
    .split(',')
    .map((origin) => origin.trim())
    .filter(Boolean)
  const origin = request.headers.get('origin')
  if (!origin || !allowed.includes(origin)) return response
  const headers = new Headers(response.headers)
  headers.set('access-control-allow-origin', origin)
  headers.set('vary', 'origin')
  headers.set('access-control-allow-headers', 'authorization, content-type, x-admin-token')
  headers.set('access-control-allow-methods', 'GET, POST, OPTIONS')
  headers.set('access-control-max-age', '600')
  return new Response(response.body, { status: response.status, headers })
}

/** Maximum accepted request body. Anything larger is rejected before parsing. */
export const MAX_BODY_BYTES = 8 * 1024

const bodyEncoder = new TextEncoder()

export async function readJson(request: Request): Promise<Record<string, unknown>> {
  const contentType = request.headers.get('content-type') ?? ''
  assert(contentType.includes('application/json'), 415, 'unsupported_media_type', 'Expected application/json')
  // Reject a declared oversize body before reading it, and measure the decoded bytes rather
  // than UTF-16 code units so multi-byte input cannot slip past the cap.
  const declared = Number.parseInt(request.headers.get('content-length') ?? '', 10)
  assert(!Number.isFinite(declared) || declared <= MAX_BODY_BYTES, 413, 'payload_too_large', 'Request body is too large')
  const raw = await request.text()
  assert(bodyEncoder.encode(raw).length <= MAX_BODY_BYTES, 413, 'payload_too_large', 'Request body is too large')
  let parsed: unknown
  try {
    parsed = JSON.parse(raw)
  } catch {
    throw new ApiError(400, 'invalid_json', 'Body is not valid JSON')
  }
  assert(parsed !== null && typeof parsed === 'object' && !Array.isArray(parsed), 400, 'invalid_json', 'Body must be an object')
  return parsed as Record<string, unknown>
}

export function requireString(body: Record<string, unknown>, field: string, maxLength = 320): string {
  const value = body[field]
  assert(typeof value === 'string', 400, 'invalid_field', `${field} must be a string`)
  const trimmed = value.trim()
  assert(trimmed.length > 0, 400, 'invalid_field', `${field} is required`)
  assert(trimmed.length <= maxLength, 400, 'invalid_field', `${field} is too long`)
  return trimmed
}

/** Like [requireString] but a missing, null or blank value becomes null instead of an error. */
export function optionalString(
  body: Record<string, unknown>,
  field: string,
  maxLength = 320
): string | null {
  const value = body[field]
  if (value === undefined || value === null) return null
  assert(typeof value === 'string', 400, 'invalid_field', `${field} must be a string`)
  const trimmed = value.trim()
  assert(trimmed.length <= maxLength, 400, 'invalid_field', `${field} is too long`)
  return trimmed.length > 0 ? trimmed : null
}

export type IdentifierKind = 'email' | 'phone'

export interface NormalizedIdentifier {
  kind: IdentifierKind
  value: string
}

/**
 * Accepts an email address or a phone number. Phone numbers are reduced to digits so the
 * same number with "+", "00", spaces or dashes always maps to one account.
 */
export function normalizeIdentifier(raw: string): NormalizedIdentifier {
  const value = raw.trim()
  if (value.includes('@')) {
    const email = value.toLowerCase()
    assert(
      /^[a-z0-9.!#$%&'*+/=?^_`{|}~-]+@[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?(?:\.[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?)+$/.test(email),
      400,
      'invalid_identifier',
      'Enter a valid email address or phone number'
    )
    return { kind: 'email', value: email }
  }
  const digits = value.replace(/[^\d]/g, '').replace(/^00/, '')
  assert(digits.length >= 8 && digits.length <= 15, 400, 'invalid_identifier', 'Enter a valid email address or phone number')
  return { kind: 'phone', value: digits }
}

export function maskIdentifier(identifier: NormalizedIdentifier): string {
  if (identifier.kind === 'email') {
    const [local, domain] = identifier.value.split('@')
    const head = local.slice(0, 2)
    return `${head}${'*'.repeat(Math.max(1, local.length - 2))}@${domain}`
  }
  const digits = identifier.value
  return `${digits.slice(0, 3)}${'*'.repeat(Math.max(1, digits.length - 5))}${digits.slice(-2)}`
}

export async function identifierIndex(env: Env, identifier: NormalizedIdentifier): Promise<string> {
  return hmacHex(env.MASTER_KEY, 'identifier', `${identifier.kind}:${identifier.value}`)
}

/**
 * Fixed window counter used for login, OTP and registration throttling.
 *
 * The increment is a single atomic UPSERT ... RETURNING. A read-then-write sequence loses
 * concurrent increments, which let a parallel client exceed every limit (verified by
 * test/security-probe.mjs before this fix).
 */
export async function hitRateLimit(
  env: Env,
  bucket: string,
  limit: number,
  windowSeconds: number
): Promise<RateLimit> {
  const now = Date.now()
  const windowMs = windowSeconds * 1000
  const windowStart = Math.floor(now / windowMs) * windowMs
  const key = await hmacHex(env.MASTER_KEY, 'rate', bucket)
  const row = await env.DB.prepare(
    `INSERT INTO rate_limits (key, window_start, count) VALUES (?, ?, 1)
     ON CONFLICT(key) DO UPDATE SET
       count = CASE WHEN rate_limits.window_start = excluded.window_start
                    THEN rate_limits.count + 1 ELSE 1 END,
       window_start = excluded.window_start
     RETURNING window_start, count`
  )
    .bind(key, windowStart)
    .first<{ window_start: number; count: number }>()

  // Fail closed: an unreadable counter must never be treated as "allowed".
  assert(row, 500, 'rate_limit_unavailable', 'Could not apply the request limit')
  const count = row!.count
  const start = row!.window_start

  if (count === 1 && Math.random() < 0.05) {
    // Opportunistic cleanup on a small share of new buckets, so a flood of unique identifiers
    // cannot turn every request into a table-wide DELETE.
    await env.DB.prepare('DELETE FROM rate_limits WHERE window_start < ?').bind(now - 24 * 60 * 60 * 1000).run()
  }

  return {
    allowed: count <= limit,
    count,
    retryAfterSeconds: Math.max(1, Math.ceil((start + windowMs - now) / 1000)),
  }
}

export function clientIp(request: Request): string {
  return request.headers.get('cf-connecting-ip') ?? '0.0.0.0'
}

/** True only when the request was addressed to a loopback host (local `wrangler dev`). */
export function isLocalRequest(request: Request): boolean {
  const host = new URL(request.url).hostname.toLowerCase()
  return host === 'localhost' || host === '127.0.0.1' || host === '::1' || host === '[::1]'
}

/** Keyed hash of a bearer token: a leaked sessions table alone cannot be matched to tokens. */
export async function sessionTokenHash(masterKey: string, token: string): Promise<string> {
  return hmacHex(masterKey, 'session', token)
}

export function bearerToken(request: Request): string | null {
  const header = request.headers.get('authorization') ?? ''
  const match = /^Bearer ([A-Za-z0-9_-]{20,})$/.exec(header)
  return match ? match[1] : null
}

export function adminTokenValid(request: Request, env: Env): boolean {
  const provided = request.headers.get('x-admin-token') ?? ''
  if (!env.ADMIN_TOKEN || env.ADMIN_TOKEN.length < 24) return false
  let diff = provided.length ^ env.ADMIN_TOKEN.length
  const max = Math.max(provided.length, env.ADMIN_TOKEN.length)
  for (let i = 0; i < max; i++) {
    diff |= (provided.charCodeAt(i) || 0) ^ (env.ADMIN_TOKEN.charCodeAt(i) || 0)
  }
  return diff === 0
}

/**
 * Validates the machine token used by the VPN node's sync job.
 *
 * A missing or short secret can never authenticate, so a deployment that forgets to set
 * SYNC_TOKEN stays closed instead of accepting an empty header.
 */
export function syncTokenValid(request: Request, env: Env): boolean {
  const provided = request.headers.get('x-sync-token') ?? ''
  if (!env.SYNC_TOKEN || env.SYNC_TOKEN.length < 32) return false
  return timingSafeEqual(provided, env.SYNC_TOKEN)
}

export function nowSeconds(): number {
  return Math.floor(Date.now() / 1000)
}
