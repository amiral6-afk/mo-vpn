// Smoke test for the pure functions. No Cloudflare runtime needed:
//   node --experimental-strip-types test/smoke.mjs
import assert from 'node:assert/strict'
import {
  decryptAtRest,
  encryptAtRest,
  hashPassword,
  hmacHex,
  randomDigits,
  timingSafeEqual,
  verifyPassword
} from '../src/crypto.ts'
import { maskIdentifier, normalizeIdentifier } from '../src/util.ts'
import { __test } from '../src/index.ts'

const key = Buffer.from('0123456789abcdef0123456789abcdef').toString('base64')

// AES-256-GCM at rest
const secret = 'ali.rezaei@example.com'
const sealed = await encryptAtRest(key, secret)
assert.notEqual(sealed, secret)
assert.match(sealed, /^v1:/)
assert.equal(await decryptAtRest(key, sealed), secret)
const tampered = sealed.slice(0, -2) + (sealed.endsWith('AA') ? 'BB' : 'AA')
assert.equal(await decryptAtRest(key, tampered), null)

// PBKDF2 password hashing
const stored = await hashPassword('correct-horse-9')
assert.match(stored, /^p1\$210000\$/)
assert.equal(await verifyPassword('correct-horse-9', stored), true)
assert.equal(await verifyPassword('correct-horse-8', stored), false)
assert.equal(await verifyPassword('anything', 'garbage'), false)
const saltedAgain = await hashPassword('correct-horse-9')
assert.notEqual(stored, saltedAgain, 'each hash must use a fresh salt')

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
