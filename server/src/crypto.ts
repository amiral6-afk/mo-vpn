/**
 * Cryptography helpers. Everything runs on Web Crypto so no dependency is needed:
 * - Passwords: PBKDF2-SHA256 (100,000 rounds) over an HMAC-SHA256 pepper derived from MASTER_KEY,
 *   with a random 16 byte salt per user. The pepper keeps a leaked users table alone useless for
 *   an offline attack, because the attacker also needs the Worker secret.
 * - Values at rest: AES-256-GCM with a key derived from MASTER_KEY for this purpose and the field
 *   name as additional authenticated data, so a ciphertext copied into another column does not
 *   decrypt.
 * - Blind indexes, OTP hashes and session hashes: HMAC-SHA256 with a separate key per usage,
 *   derived from MASTER_KEY.
 */

const encoder = new TextEncoder()
const decoder = new TextDecoder()

/**
 * The deployed Cloudflare Workers runtime rejects PBKDF2 with more than 100,000 iterations
 * (`NotSupportedError: Pbkdf2 failed: iteration counts above 100000 are not supported`).
 * Local `wrangler dev`, workerd and Node do not apply this cap, so a larger value passes every
 * local test and fails only in production. Do not raise it; the pepper above adds the extra cost.
 */
export const PBKDF2_ITERATIONS = 100_000

export function toBase64Url(bytes: ArrayBuffer | Uint8Array): string {
  const view = bytes instanceof Uint8Array ? bytes : new Uint8Array(bytes)
  let binary = ''
  for (const byte of view) binary += String.fromCharCode(byte)
  return btoa(binary).replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/, '')
}

export function fromBase64Url(value: string): Uint8Array {
  const padded = value.replace(/-/g, '+').replace(/_/g, '/').padEnd(Math.ceil(value.length / 4) * 4, '=')
  const binary = atob(padded)
  const bytes = new Uint8Array(binary.length)
  for (let i = 0; i < binary.length; i++) bytes[i] = binary.charCodeAt(i)
  return bytes
}

/** Validates the configured key and returns its raw 32 bytes. */
function keyBytes(masterKey: string): Uint8Array {
  const raw = fromBase64Url(masterKey)
  if (raw.length !== 32) throw new Error('MASTER_KEY must be 32 base64 encoded bytes')
  return raw
}

/** Derives independent 32 byte key material for one usage from MASTER_KEY. */
async function deriveKeyMaterial(masterKey: string, usage: string): Promise<Uint8Array> {
  const material = await crypto.subtle.importKey('raw', keyBytes(masterKey), { name: 'HMAC', hash: 'SHA-256' }, false, [
    'sign'
  ])
  const derived = await crypto.subtle.sign('HMAC', material, encoder.encode(usage))
  return new Uint8Array(derived)
}

async function importAesKey(masterKey: string): Promise<CryptoKey> {
  const material = await deriveKeyMaterial(masterKey, 'aes-key:v2')
  return crypto.subtle.importKey('raw', material, 'AES-GCM', false, ['encrypt', 'decrypt'])
}

/** Key of the first release, which used MASTER_KEY directly. Decrypt only. */
async function importLegacyAesKey(masterKey: string): Promise<CryptoKey> {
  return crypto.subtle.importKey('raw', keyBytes(masterKey), 'AES-GCM', false, ['decrypt'])
}

async function importHmacKey(masterKey: string, usage: string): Promise<CryptoKey> {
  const derived = await deriveKeyMaterial(masterKey, `hmac-key:${usage}`)
  return crypto.subtle.importKey('raw', derived, { name: 'HMAC', hash: 'SHA-256' }, false, ['sign'])
}

export async function hmacHex(masterKey: string, usage: string, message: string): Promise<string> {
  const key = await importHmacKey(masterKey, usage)
  const signature = await crypto.subtle.sign('HMAC', key, encoder.encode(message))
  return [...new Uint8Array(signature)].map((b) => b.toString(16).padStart(2, '0')).join('')
}

/** Constant time comparison for hex or base64 strings of equal length. */
export function timingSafeEqual(a: string, b: string): boolean {
  if (a.length !== b.length) return false
  let diff = 0
  for (let i = 0; i < a.length; i++) diff |= a.charCodeAt(i) ^ b.charCodeAt(i)
  return diff === 0
}

export async function sha256Hex(value: string): Promise<string> {
  const digest = await crypto.subtle.digest('SHA-256', encoder.encode(value))
  return [...new Uint8Array(digest)].map((b) => b.toString(16).padStart(2, '0')).join('')
}

export function randomToken(byteLength = 32): string {
  const bytes = new Uint8Array(byteLength)
  crypto.getRandomValues(bytes)
  return toBase64Url(bytes)
}

export function randomDigits(length: number): string {
  const bytes = new Uint8Array(length)
  crypto.getRandomValues(bytes)
  let out = ''
  for (const byte of bytes) out += String(byte % 10)
  return out
}

/**
 * Server-side pepper: HMAC-SHA256 of the password under a MASTER_KEY-derived key. The PBKDF2
 * input is the base64url text of this tag, never the password itself.
 */
async function pepperPassword(masterKey: string, password: string): Promise<string> {
  return toBase64Url(await hmacBytes(masterKey, 'password-pepper', password))
}

async function hmacBytes(masterKey: string, usage: string, message: string): Promise<ArrayBuffer> {
  const key = await importHmacKey(masterKey, usage)
  return crypto.subtle.sign('HMAC', key, encoder.encode(message))
}

/** Returns "p2:<iterations>:<salt>:<hash>" with base64url parts. */
export async function hashPassword(masterKey: string, password: string): Promise<string> {
  const salt = new Uint8Array(16)
  crypto.getRandomValues(salt)
  const hash = await derivePassword(await pepperPassword(masterKey, password), salt, PBKDF2_ITERATIONS)
  return `p2$${PBKDF2_ITERATIONS}$${toBase64Url(salt)}$${toBase64Url(hash)}`
}

/**
 * Verifies a stored hash. Accepts the first-release "p1" format (no pepper) so an existing
 * account can still sign in; [passwordNeedsRehash] then asks the caller to store a "p2" hash.
 */
export async function verifyPassword(masterKey: string, password: string, stored: string): Promise<boolean> {
  const parts = stored.split('$')
  if (parts.length !== 4) return false
  const version = parts[0]
  if (version !== 'p1' && version !== 'p2') return false
  const iterations = Number.parseInt(parts[1], 10)
  // A hash above the runtime ceiling cannot be derived here (and was never produced on Workers).
  if (!Number.isFinite(iterations) || iterations < 1 || iterations > PBKDF2_ITERATIONS) return false
  let salt: Uint8Array
  try {
    salt = fromBase64Url(parts[2])
  } catch {
    return false
  }
  const expected = parts[3]
  const secret = version === 'p2' ? await pepperPassword(masterKey, password) : password
  try {
    const actual = toBase64Url(await derivePassword(secret, salt, iterations))
    return timingSafeEqual(actual, expected)
  } catch {
    return false
  }
}

/** True for a hash written before the peppered "p2" format. */
export function passwordNeedsRehash(stored: string): boolean {
  return !stored.startsWith('p2$')
}

async function derivePassword(secret: string, salt: Uint8Array, iterations: number): Promise<ArrayBuffer> {
  const key = await crypto.subtle.importKey('raw', encoder.encode(secret), 'PBKDF2', false, ['deriveBits'])
  return crypto.subtle.deriveBits({ name: 'PBKDF2', hash: 'SHA-256', salt, iterations }, key, 256)
}

/**
 * Returns "v2:<iv>:<ciphertext>" with base64url parts. [purpose] names the column the value
 * belongs to and is authenticated as AES-GCM additional data.
 */
export async function encryptAtRest(masterKey: string, plaintext: string, purpose: string): Promise<string> {
  const key = await importAesKey(masterKey)
  const iv = new Uint8Array(12)
  crypto.getRandomValues(iv)
  const ciphertext = await crypto.subtle.encrypt(
    { name: 'AES-GCM', iv, additionalData: encoder.encode(purpose) },
    key,
    encoder.encode(plaintext)
  )
  return `v2:${toBase64Url(iv)}:${toBase64Url(ciphertext)}`
}

/**
 * Reads a value written by [encryptAtRest]. Also accepts the first-release "v1" format, which
 * had no purpose binding, so existing rows stay readable. Returns null on any failure.
 */
export async function decryptAtRest(masterKey: string, payload: string, purpose: string): Promise<string | null> {
  const parts = payload.split(':')
  if (parts.length !== 3) return null
  const version = parts[0]
  if (version !== 'v1' && version !== 'v2') return null
  try {
    const iv = fromBase64Url(parts[1])
    const ciphertext = fromBase64Url(parts[2])
    const plaintext = version === 'v2'
      ? await crypto.subtle.decrypt(
          { name: 'AES-GCM', iv, additionalData: encoder.encode(purpose) },
          await importAesKey(masterKey),
          ciphertext
        )
      : await crypto.subtle.decrypt({ name: 'AES-GCM', iv }, await importLegacyAesKey(masterKey), ciphertext)
    return decoder.decode(plaintext)
  } catch {
    return null
  }
}
