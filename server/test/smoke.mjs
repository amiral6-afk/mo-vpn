// Smoke test for the pure functions. No Cloudflare runtime needed:
//   node --experimental-strip-types test/smoke.mjs
import assert from 'node:assert/strict'
import {
  PBKDF2_ITERATIONS,
  decryptAtRest,
  encryptAtRest,
  hashPassword,
  hmacHex,
  passwordNeedsRehash,
  randomDigits,
  timingSafeEqual,
  verifyPassword
} from '../src/crypto.ts'
import { maskIdentifier, normalizeIdentifier } from '../src/util.ts'
import { __test } from '../src/index.ts'

const key = Buffer.from('0123456789abcdef0123456789abcdef').toString('base64')
const otherKey = Buffer.from('fedcba9876543210fedcba9876543210').toString('base64')
const b64u = (bytes) => Buffer.from(bytes).toString('base64url')

// AES-256-GCM at rest, bound to the field name
const secret = 'ali.rezaei@example.com'
const sealed = await encryptAtRest(key, secret, 'identifier')
assert.notEqual(sealed, secret)
assert.match(sealed, /^v2:/)
assert.equal(await decryptAtRest(key, sealed, 'identifier'), secret)
assert.equal(await decryptAtRest(key, sealed, 'subscription_url'), null, 'a value must not decrypt in another column')
assert.equal(await decryptAtRest(otherKey, sealed, 'identifier'), null)
const tampered = sealed.slice(0, -2) + (sealed.endsWith('AA') ? 'BB' : 'AA')
assert.equal(await decryptAtRest(key, tampered, 'identifier'), null)

// A first-release v1 row (no purpose binding) stays readable.
const rawKey = await crypto.subtle.importKey('raw', Buffer.from(key, 'base64'), 'AES-GCM', false, ['encrypt'])
const legacyIv = crypto.getRandomValues(new Uint8Array(12))
const legacyCipher = await crypto.subtle.encrypt({ name: 'AES-GCM', iv: legacyIv }, rawKey, new TextEncoder().encode(secret))
const legacySealed = `v1:${b64u(legacyIv)}:${b64u(new Uint8Array(legacyCipher))}`
assert.equal(await decryptAtRest(key, legacySealed, 'identifier'), secret)

// Peppered PBKDF2 password hashing
assert.ok(PBKDF2_ITERATIONS <= 100_000, 'the deployed Workers runtime rejects more than 100,000 rounds')
const stored = await hashPassword(key, 'correct-horse-9')
assert.match(stored, /^p2\$100000\$/)
assert.equal(await verifyPassword(key, 'correct-horse-9', stored), true)
assert.equal(await verifyPassword(key, 'correct-horse-8', stored), false)
assert.equal(await verifyPassword(key, 'anything', 'garbage'), false)
assert.equal(await verifyPassword(otherKey, 'correct-horse-9', stored), false, 'a hash is bound to MASTER_KEY')
assert.equal(passwordNeedsRehash(stored), false)
const saltedAgain = await hashPassword(key, 'correct-horse-9')
assert.notEqual(stored, saltedAgain, 'each hash must use a fresh salt')

// A first-release p1 hash (no pepper) still verifies; the login path rehashes it to p2.
const legacySalt = crypto.getRandomValues(new Uint8Array(16))
const legacyBase = await crypto.subtle.importKey('raw', new TextEncoder().encode('correct-horse-9'), 'PBKDF2', false, ['deriveBits'])
const legacyBits = await crypto.subtle.deriveBits({ name: 'PBKDF2', hash: 'SHA-256', salt: legacySalt, iterations: 100_000 }, legacyBase, 256)
const legacyPw = `p1$100000$${b64u(legacySalt)}$${b64u(new Uint8Array(legacyBits))}`
assert.equal(await verifyPassword(key, 'correct-horse-9', legacyPw), true)
assert.equal(await verifyPassword(key, 'correct-horse-8', legacyPw), false)
assert.equal(passwordNeedsRehash(legacyPw), true)
// A p1 row above the Workers ceiling can never be derived on the deployed runtime.
assert.equal(await verifyPassword(key, 'correct-horse-9', legacyPw.replace('$100000$', '$210000$')), false)

// Identifier handling
assert.deepEqual(normalizeIdentifier(' Ali.Rezaei@Example.COM '), { kind: 'email', value: 'ali.rezaei@example.com' })
assert.deepEqual(normalizeIdentifier('+98 912 345 6789'), { kind: 'phone', value: '989123456789' })
assert.deepEqual(normalizeIdentifier('00989123456789'), { kind: 'phone', value: '989123456789' })
assert.throws(() => normalizeIdentifier('not-an-identifier'), /valid email/)
assert.throws(() => normalizeIdentifier('+1 23'), /valid email/)
assert.equal(maskIdentifier({ kind: 'email', value: 'ali.rezaei@example.com' }), 'al********@example.com')
assert.equal(maskIdentifier({ kind: 'phone', value: '989123456789' }), '989*******89')

// Password policy rejects the design's "exactly 8 digits" rule
assert.throws(() => __test.validatePassword('12345678'), /only digits/)
assert.throws(() => __test.validatePassword('short1'), /at least 8/)
__test.validatePassword('a-strong-passphrase')

// Entitlement: only a live plan with quota left may produce a working credential. Every one
// of these rows is a case that used to count as active when only the expiry date was checked.
const now = 1_800_000_000
const live = {
  plan_id: 'p1',
  plan_expires_at: now + 86_400,
  traffic_total_bytes: 10 * 1024,
  traffic_used_bytes: 1024,
  status: 'active'
}
assert.deepEqual(__test.evaluateEntitlement(live, now), {
  active: true,
  reason: 'active',
  expiresAt: now + 86_400,
  trafficExhausted: false
})
assert.equal(__test.evaluateEntitlement({ ...live, plan_id: null }, now).reason, 'no_plan')
assert.equal(__test.evaluateEntitlement({ ...live, plan_expires_at: now }, now).reason, 'expired')
assert.equal(__test.evaluateEntitlement({ ...live, plan_expires_at: null }, now).reason, 'expired')
assert.equal(__test.evaluateEntitlement({ ...live, traffic_used_bytes: 10 * 1024 }, now).reason, 'traffic_exhausted')
assert.equal(__test.evaluateEntitlement({ ...live, traffic_used_bytes: 99 * 1024 }, now).reason, 'traffic_exhausted')
assert.equal(__test.evaluateEntitlement({ ...live, status: 'blocked' }, now).reason, 'blocked')
assert.equal(__test.evaluateEntitlement(live, now, false).reason, 'no_plan', 'a missing plan row is not access')
assert.equal(__test.evaluateEntitlement({ ...live, traffic_total_bytes: 0 }, now).active, true, 'unmetered plan')

// OTP and HMAC helpers
assert.equal(randomDigits(6).length, 6)
assert.match(randomDigits(6), /^\d{6}$/)
assert.equal(await hmacHex(key, 'otp', 'x'), await hmacHex(key, 'otp', 'x'))
assert.notEqual(await hmacHex(key, 'otp', 'x'), await hmacHex(key, 'identifier', 'x'))
assert.equal(timingSafeEqual('abc123', 'abc123'), true)
assert.equal(timingSafeEqual('abc123', 'abc124'), false)
assert.equal(timingSafeEqual('abc', 'abcd'), false)

console.log('smoke: all assertions passed')
