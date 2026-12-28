// Authorized security probe for the MO VPN account API.
//
// It only talks to a server you point it at. Refuses non-loopback hosts unless --force
// is passed, because it creates accounts and burns rate-limit budget.
//
//   node test/security-probe.mjs --base http://127.0.0.1:8787
//
// Every check reports PASS (server resisted), FAIL (server was weak) or INFO (needs a
// human decision). Exit code is 1 when any FAIL is reported, so CI can gate on it.
import { randomUUID } from 'node:crypto'

const args = process.argv.slice(2)
const baseArg = args.includes('--base') ? args[args.indexOf('--base') + 1] : 'http://127.0.0.1:8787'
const force = args.includes('--force')
const base = new URL(baseArg)
const API = `${base.origin}/api/v1`

if (!['127.0.0.1', 'localhost', '::1'].includes(base.hostname) && !force) {
  console.error(`Refusing to probe ${base.hostname}: pass --force if you own this server.`)
  process.exit(2)
}

let failures = 0
let passes = 0
const report = (ok, name, detail) => {
  if (ok) {
    passes++
    console.log(`PASS  ${name}${detail ? ` — ${detail}` : ''}`)
  } else {
    failures++
    console.log(`FAIL  ${name}${detail ? ` — ${detail}` : ''}`)
  }
}
const info = (name, detail) => console.log(`INFO  ${name}${detail ? ` — ${detail}` : ''}`)

const rnd = () => randomUUID().replace(/-/g, '').slice(0, 12)
const email = (tag) => `${tag}.${rnd()}@example.com`

// Cloudflare sets cf-connecting-ip and overwrites any client value. Locally, wrangler passes
// it through, so each probe run uses its own fake address and the per-IP budget stays isolated.
const probeIp = `198.18.${1 + (Math.floor(Math.random() * 250))}.${1 + (Math.floor(Math.random() * 250))}`

async function call(path, { method = 'GET', token, body, headers = {}, raw } = {}) {
  const init = { method, headers: { 'cf-connecting-ip': probeIp, ...headers } }
  if (token) init.headers.authorization = `Bearer ${token}`
  if (body !== undefined) {
    init.headers['content-type'] = 'application/json'
    init.body = JSON.stringify(body)
  }
  if (raw !== undefined) init.body = raw
  const response = await fetch(API + path, init)
  let payload = null
  try {
    payload = await response.json()
  } catch {
    /* empty or non-json body */
  }
  return { status: response.status, payload, headers: response.headers }
}

const concurrency = (n, fn) => Promise.all(Array.from({ length: n }, (_, i) => fn(i)))

// --------------------------------------------------------------------------- health
{
  const health = await call('/health')
  report(health.status === 200 && health.payload?.ok === true, 'health endpoint responds')
  report(
    health.headers.get('cache-control') === 'no-store',
    'API responses are not cacheable',
    `cache-control: ${health.headers.get('cache-control')}`
  )
  report(
    Boolean(health.headers.get('x-content-type-options')),
    'nosniff header present'
  )
  if (!health.headers.get('strict-transport-security')) {
    info('HSTS missing', 'add it for the https origin (not sent on plain http)')
  }
}

// --------------------------------------------------------------------------- auth basics
const victim = email('victim')
const password = 'correct-horse-battery'
const registration = await call('/auth/register', { method: 'POST', body: { identifier: victim, password } })
info(
  'app-shaped registration (identifier + password, no OTP code)',
  `HTTP ${registration.status} ${registration.payload?.error?.code ?? ''}`
)

// The app shown above never sends an OTP code, while this server requires one. Prove the
// mismatch is total, then register the way the server expects so the rest of the probe runs.
const otp = await call('/auth/otp/request', {
  method: 'POST',
  body: { identifier: victim, purpose: 'register' }
})
if (otp.payload?.devCode) {
  const created = await call('/auth/register', {
    method: 'POST',
    body: { identifier: victim, code: otp.payload.devCode, password }
  })
  report(created.status === 200 && Boolean(created.payload?.token), 'register with OTP code works')
} else {
  info('DEV_MODE is off', 'registration cannot be completed by this probe')
}

const signedIn = await call('/auth/login', { method: 'POST', body: { identifier: victim, password } })
report(signedIn.status === 200 && Boolean(signedIn.payload?.token), 'password login works')
const token = signedIn.payload?.token ?? ''

const wrong = await call('/auth/login', { method: 'POST', body: { identifier: victim, password: 'wrong-password-1' } })
report(wrong.status === 401, 'wrong password is rejected')

const usernameLogin = await call('/auth/login', {
  method: 'POST',
  body: { identifier: 'someusername', password }
})
report(usernameLogin.status === 400, 'non-email/phone login is rejected', `HTTP ${usernameLogin.status}`)

// --------------------------------------------------------------------------- BOLA / IDOR
{
  const me = await call('/me', { token })
  report(me.status === 200 && me.payload?.user?.id, 'bearer token reads own account')

  const noToken = await call('/me')
  report(noToken.status === 401, 'unauthenticated /me is rejected')

  const tampered = token.slice(0, -1) + (token.endsWith('A') ? 'B' : 'A')
  const badToken = await call('/me', { token: tampered })
  report(badToken.status === 401, 'tampered token is rejected')

  const one = await call('/orders', { token })
  const two = await call('/orders', { token: token.slice(0, 8) })
  report(one.status === 200 && two.status === 401, 'orders are scoped to the caller token')

  const admin = await call('/admin/users')
  report(admin.status === 401, 'admin route without token is rejected')

  const adminWrong = await call('/admin/users', { headers: { 'x-admin-token': 'a'.repeat(64) } })
  report(adminWrong.status === 401, 'admin route with wrong token is rejected')

  const selfPaid = await call(`/admin/orders/${randomUUID()}/paid`, {
    method: 'POST',
    token,
    headers: { 'x-admin-token': token }
  })
  report(selfPaid.status === 401, 'session token cannot be used as admin token')
}

// --------------------------------------------------------------------------- injection
{
  const created = await call('/orders', { method: 'POST', token, body: { plan_id: 'p1' } })
  report(created.status === 200 && created.payload?.order?.status === 'pending', 'order creation works')

  const injected = await call('/orders', {
    method: 'POST',
    token,
    body: { plan_id: "p1' OR 1=1 --" }
  })
  report(injected.status === 404, 'plan_id injection does not match a plan', `HTTP ${injected.status}`)

  const big = await call('/auth/login', {
    method: 'POST',
    raw: JSON.stringify({ identifier: 'a'.repeat(9000), password: 'x' }),
    headers: { 'content-type': 'application/json' }
  })
  report(big.status === 413, 'oversized JSON is refused', `HTTP ${big.status}`)

  const wrongType = await call('/auth/login', {
    method: 'POST',
    raw: 'identifier=a&password=b',
    headers: { 'content-type': 'application/x-www-form-urlencoded' }
  })
  report(wrongType.status === 415, 'only application/json is accepted', `HTTP ${wrongType.status}`)
}

// --------------------------------------------------------------------------- billing isolation
{
  const before = await call('/me', { token })
  const userId = before.payload?.user?.id
  report(before.payload?.user?.plan == null, 'new account starts without a plan')
  report(before.payload?.user?.subscriptionUrl == null, 'no subscription URI without a plan')

  const order = await call('/orders', { method: 'POST', token, body: { plan_id: 'p1' } })
  const orderId = order.payload?.order?.id
  report(Boolean(orderId) && order.payload?.order?.status === 'pending', 'order starts as pending')

  const afterOrder = await call('/me', { token })
  report(afterOrder.payload?.user?.plan == null, 'creating an order does not grant a plan')
  report(afterOrder.payload?.user?.subscriptionUrl == null, 'creating an order does not expose a subscription URI')

  const attempts = [
    ['no header', {}],
    ['empty token', { 'x-admin-token': '' }],
    ['session token', { 'x-admin-token': token }],
    ['order id', { 'x-admin-token': orderId }],
    ['user id', { 'x-admin-token': userId }],
    ['bearer prefix', { 'x-admin-token': `Bearer ${token}` }],
    ['padded guess', { 'x-admin-token': 'a'.repeat(24) }]
  ]
  for (const [label, headers] of attempts) {
    const paid = await call(`/admin/orders/${orderId}/paid`, { method: 'POST', headers })
    report(paid.status === 401, `order cannot be self-paid (${label})`, `HTTP ${paid.status}`)
  }

  const granted = await call(`/admin/users/${userId}/plan`, {
    method: 'POST',
    token,
    headers: { 'x-admin-token': token },
    body: { plan_id: 'p6' }
  })
  report(granted.status === 401, 'plan cannot be granted with a session token')

  const traffic = await call(`/admin/users/${userId}/traffic`, {
    method: 'POST',
    token,
    headers: { 'x-admin-token': token },
    body: { used_bytes: -1 }
  })
  report(traffic.status === 401, 'traffic cannot be edited with a session token')

  const stillPending = await call('/orders', { token })
  const mine = stillPending.payload?.orders?.find((o) => o.id === orderId)
  report(mine?.status === 'pending', 'order stays pending without an admin action')
}

// --------------------------------------------------------------------------- machine sync
{
  const account = await call('/me', { token })
  const userId = account.payload?.user?.id

  const noToken = await call('/internal/subscriptions')
  report(noToken.status === 401, 'subscription list needs the sync token')

  const sessionAsSync = await call('/internal/subscriptions', { token })
  report(sessionAsSync.status === 401, 'a user session cannot read the subscription list')

  const wrongSync = await call('/internal/subscriptions', { headers: { 'x-sync-token': 'b'.repeat(48) } })
  report(wrongSync.status === 401, 'a wrong sync token is rejected')

  const usageAsUser = await call('/internal/usage', {
    method: 'POST',
    token,
    body: { entries: [{ user_id: userId, bytes: 1024 }] }
  })
  report(usageAsUser.status === 401, 'a user session cannot report traffic')

  const anonymousUsage = await call('/internal/usage', {
    method: 'POST',
    body: { entries: [{ user_id: userId, bytes: -1 }] }
  })
  report(anonymousUsage.status === 401, 'anonymous traffic reporting is rejected')
}

// --------------------------------------------------------------------------- rate limits
{
  const victim2 = email('ratelimit')
  const attempts = await concurrency(40, () =>
    call('/auth/login', { method: 'POST', body: { identifier: victim2, password: 'wrong-password' } })
  )
  const throttled = attempts.filter((r) => r.status === 429).length
  const processed = attempts.length - throttled
  report(processed <= 10, 'login rate limit survives concurrency', `${processed}/40 requests processed (limit 10)`)
}

{
  const victim3 = email('otpburst')
  const bursts = await concurrency(12, () =>
    call('/auth/otp/request', { method: 'POST', body: { identifier: victim3, purpose: 'register' } })
  )
  const throttled = bursts.filter((r) => r.status === 429).length
  const processed = bursts.length - throttled
  report(processed <= 3, 'OTP request rate limit survives concurrency', `${processed}/12 requests processed (limit 3)`)
}

// --------------------------------------------------------------------------- OTP
{
  const otpTarget = email('otpguess')
  const start = await call('/auth/otp/request', { method: 'POST', body: { identifier: otpTarget, purpose: 'register' } })
  if (start.payload?.devCode) {
    const registered = await call('/auth/register', {
      method: 'POST',
      body: { identifier: otpTarget, code: start.payload.devCode, password }
    })
    report(registered.status === 200, 'OTP target registered')

    await call('/auth/otp/request', { method: 'POST', body: { identifier: otpTarget, purpose: 'login' } })
    const guesses = await concurrency(8, () =>
      call('/auth/login/otp', { method: 'POST', body: { identifier: otpTarget, code: '000000' } })
    )
    const rejected = guesses.filter((r) => r.status === 400 || r.status === 429).length
    report(rejected === guesses.length, 'all wrong OTP guesses are rejected', `${rejected}/${guesses.length}`)
    const locked = guesses.some((r) => r.payload?.error?.code === 'too_many_attempts')
    report(locked, 'OTP attempt cap is reached', locked ? '' : '5-attempt cap was not observed')
  } else {
    info('OTP guessing skipped', 'DEV_MODE is off, code is not observable')
  }
}

// --------------------------------------------------------------------------- enumeration
{
  const known = email('enumerate')
  await call('/auth/otp/request', { method: 'POST', body: { identifier: known, purpose: 'register' } })
  const registerProbe = await call('/auth/otp/request', { method: 'POST', body: { identifier: known, purpose: 'register' } })
  const loginProbe = await call('/auth/otp/request', { method: 'POST', body: { identifier: email('nobody'), purpose: 'login' } })
  const leaks = registerProbe.payload?.error?.code === 'already_registered' || loginProbe.payload?.error?.code === 'account_not_found'
  info(
    'account existence is observable',
    leaks ? 'OTP request reveals registered/unknown identifiers by design' : 'not observable'
  )
}

// --------------------------------------------------------------------------- password reset
{
  const requested = await call('/auth/otp/request', {
    method: 'POST',
    body: { identifier: victim, purpose: 'reset' }
  })
  if (requested.payload?.devCode) {
    const newPassword = 'new-correct-horse-2'
    const reset = await call('/auth/password/reset', {
      method: 'POST',
      body: { identifier: victim, code: requested.payload.devCode, password: newPassword }
    })
    report(reset.status === 200 && Boolean(reset.payload?.token), 'password reset completes')

    const oldSession = await call('/me', { token })
    report(oldSession.status === 401, 'password reset revokes existing sessions')

    const oldLogin = await call('/auth/login', { method: 'POST', body: { identifier: victim, password } })
    report(oldLogin.status === 401, 'old password is rejected after reset')

    const newLogin = await call('/auth/login', { method: 'POST', body: { identifier: victim, password: newPassword } })
    report(newLogin.status === 200, 'new password works')
  } else {
    info('password reset flow skipped', 'DEV_MODE is off, code is not observable')
  }
}

console.log(`\n${passes} passed, ${failures} failed`)
process.exit(failures === 0 ? 0 : 1)
