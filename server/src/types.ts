/**
 * Minimal structural types for the Workers runtime. The project deliberately has no
 * node_modules dependency, so the handful of runtime APIs used here are declared locally.
 */

export interface D1Result<T> {
  results?: T[]
  success: boolean
  meta?: { changes?: number; last_row_id?: number }
}

export interface D1PreparedStatement {
  bind(...values: unknown[]): D1PreparedStatement
  first<T = Record<string, unknown>>(column?: string): Promise<T | null>
  run(): Promise<D1Result<unknown>>
  all<T = Record<string, unknown>>(): Promise<D1Result<T>>
}

export interface D1Database {
  prepare(query: string): D1PreparedStatement
  batch(statements: D1PreparedStatement[]): Promise<unknown>
}

/** The subset of the R2 binding used for payment receipts. */
export interface R2ObjectBody {
  body: ReadableStream
  httpMetadata?: { contentType?: string }
  size: number
}

export interface R2Bucket {
  put(
    key: string,
    value: ArrayBuffer | Uint8Array,
    options?: {
      httpMetadata?: {
        contentType?: string
        contentDisposition?: string
        cacheControl?: string
      }
    }
  ): Promise<unknown>
  get(key: string): Promise<R2ObjectBody | null>
  delete(key: string | string[]): Promise<void>
}

export interface Env {
  DB: D1Database
  /** Private bucket that holds uploaded transfer receipts. */
  RECEIPTS?: R2Bucket
  /** Base64 encoded 32 byte key. Used for AES-256-GCM at rest and HMAC lookups. */
  MASTER_KEY: string
  /** Separate token for /admin routes. */
  ADMIN_TOKEN: string
  /**
   * Token for the /internal routes that the VPN node uses to read the entitled client list
   * and report traffic usage. Must not be the same value as ADMIN_TOKEN.
   */
  SYNC_TOKEN?: string
  /** Comma separated list of allowed browser origins. Empty means no CORS headers. */
  APP_ORIGINS?: string
  /** Optional URL that receives {identifier, code, purpose} to deliver OTP codes. */
  OTP_WEBHOOK_URL?: string
  /** Optional payment redirect template with {order} and {amount} placeholders. */
  PAYMENT_URL_TEMPLATE?: string
  /** Host, port and transport used to build the vless:// subscription URI. */
  VLESS_HOST?: string
  VLESS_PORT?: string
  VLESS_SNI?: string
  VLESS_WS_PATH?: string
  SUPPORT_TELEGRAM?: string
  SUPPORT_EMAIL?: string
  /** Owner card that receives manual card-to-card transfers. Digits only. */
  PAYMENT_CARD_NUMBER?: string
  PAYMENT_CARD_HOLDER?: string
  PAYMENT_CARD_BANK?: string
  /** Optional JSON array of extra payment notes shown before the card number. */
  PAYMENT_NOTES?: string
  SESSION_TTL_DAYS?: string
  /** Set to "1" only for local testing: returns the OTP code in the response. */
  DEV_MODE?: string
}

export interface ExecutionContext {
  waitUntil(promise: Promise<unknown>): void
}

export interface RateLimit {
  allowed: boolean
  count: number
  retryAfterSeconds: number
}
