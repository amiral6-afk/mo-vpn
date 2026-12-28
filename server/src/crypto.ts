/**
 * Cryptography helpers. Everything runs on Web Crypto so no dependency is needed:
 * - PBKDF2-SHA256 for passwords (210k iterations, 16 byte salt per user)
 * - HMAC-SHA256 for blind indexes (identifier lookup, OTP hashes)
 * - AES-256-GCM for values stored at rest (identifier, subscription UUID)
 */

const encoder = new TextEncoder()
const decoder = new TextDecoder()

export const PBKDF2_ITERATIONS = 210_000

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

/** Splits the configured key into independent material for AES and HMAC. */
function keyBytes(masterKey: string): Uint8Array {
  const raw = fromBase64Url(masterKey)
  if (raw.length !== 32) throw new Error('MASTER_KEY must be 32 base64 encoded bytes')
  return raw
}

async function importAesKey(masterKey: string): Promise<CryptoKey> {
  return crypto.subtle.importKey('raw', keyBytes(masterKey), 'AES-GCM', false, ['encrypt', 'decrypt'])
}

async function importHmacKey(masterKey: string, usage: string): Promise<CryptoKey> {
  const material = await crypto.subtle.importKey('raw', keyBytes(masterKey), { name: 'HMAC', hash: 'SHA-256' }, false, [
    'sign'
  ])
  const derived = await crypto.subtle.sign('HMAC', material, encoder.encode(`hmac-key:${usage}`))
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

export async function hashPassword(password: string): Promise<string> {
  const salt = new Uint8Array(16)
  crypto.getRandomValues(salt)
  const hash = await derivePassword(password, salt, PBKDF2_ITERATIONS)
  return `p1$${PBKDF2_ITERATIONS}$${toBase64Url(salt)}$${toBase64Url(hash)}`
}

export async function verifyPassword(password: string, stored: string): Promise<boolean> {
  const parts = stored.split('$')
  if (parts.length !== 4 || parts[0] !== 'p1') return false
  const iterations = Number.parseInt(parts[1], 10)
  if (!Number.isFinite(iterations) || iterations < 100_000) return false
  const salt = fromBase64Url(parts[2])
  const expected = parts[3]
  const actual = toBase64Url(await derivePassword(password, salt, iterations))
  return timingSafeEqual(actual, expected)
}

async function derivePassword(password: string, salt: Uint8Array, iterations: number): Promise<ArrayBuffer> {
  const key = await crypto.subtle.importKey('raw', encoder.encode(password), 'PBKDF2', false, ['deriveBits'])
  return crypto.subtle.deriveBits({ name: 'PBKDF2', hash: 'SHA-256', salt, iterations }, key, 256)
}

/** Returns "v1:<iv>:<ciphertext>" with base64url parts. */
export async function encryptAtRest(masterKey: string, plaintext: string): Promise<string> {
  const key = await importAesKey(masterKey)
  const iv = new Uint8Array(12)
  crypto.getRandomValues(iv)
  const ciphertext = await crypto.subtle.encrypt({ name: 'AES-GCM', iv }, key, encoder.encode(plaintext))
  return `v1:${toBase64Url(iv)}:${toBase64Url(ciphertext)}`
}

export async function decryptAtRest(masterKey: string, payload: string): Promise<string | null> {
  const parts = payload.split(':')
  if (parts.length !== 3 || parts[0] !== 'v1') return null
  try {
    const key = await importAesKey(masterKey)
    const plaintext = await crypto.subtle.decrypt(
      { name: 'AES-GCM', iv: fromBase64Url(parts[1]) },
      key,
      fromBase64Url(parts[2])
    )
    return decoder.decode(plaintext)
  } catch {
    return null
  }
}
