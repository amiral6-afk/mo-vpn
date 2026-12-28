// End-to-end entitlement test: does a paid account keep working for free?
//
// It needs the admin and sync tokens because it drives the whole billing lifecycle:
//   node test/entitlement.mjs --base http://127.0.0.1:8787 \
//     --admin-token "$ADMIN_TOKEN" --sync-token "$SYNC_TOKEN"
//
// The tokens can also come from the ADMIN_TOKEN / SYNC_TOKEN environment variables.
// Run it against `wrangler dev` only; it creates and modifies accounts.
import { randomUUID } from 'node:crypto'

const args = process.argv.slice(2)
const option = (name, fallback) => {
  const index = args.indexOf(`--${name}`)
  return index >= 0 ? args[index + 1] : fallback
}
const base = new URL(option('base', 'http://127.0.0.1:8787'))
const adminToken = option('admin-token', process.env.ADMIN_TOKEN ?? '')
const syncToken = option('sync-token', process.env.SYNC_TOKEN ?? '')
const force = args.includes('--force')

if (!['127.0.0.1', 'localhost', '::1'].includes(base.hostname) && !force) {
  console.error(`Refusing to run against ${base.hostname}: pass --force if you own this server.`)
  process.exit(2)
}
if (!adminToken || !syncToken) {
  console.error('ADMIN_TOKEN and SYNC_TOKEN are required (arguments or environment).')
  process.exit(2)
}

const API = `${base.origin}/api/v1`
const probeIp = `198.18.${1 + Math.floor(Math.random() * 250)}.${1 + Math.floor(Math.random() * 250)}`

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

async function call(path, { method = 'GET', token, body, headers = {} } = {}) {
  const init = { method, headers: { 'cf-connecting-ip': probeIp, ...headers } }
  if (token) init.headers.authorization = `Bearer ${token}`
  if (body !== undefined) {
    init.headers['content-type'] = 'application/json'
    init.body = JSON.stringify(body)
  }
  const response = await fetch(API + path, init)
  let payload = null
  try {
    payload = await response.json()
  } catch {
    /* empty body */
  }
  return { status: response.status, payload }
}

const admin = (path, init = {}) => call(path, { ...init, headers: { 'x-admin-token': adminToken } })
const sync = (path, init = {}) => call(path, { ...init, headers: { 'x-sync-token': syncToken } })

const email = `entitlement.${randomUUID().replace(/-/g, '').slice(0, 12)}@example.com`
const password = 'correct-horse-battery'

// ---------------------------------------------------------------- registration
const otp = await call('/auth/otp/request', { method: 'POST', body: { identifier: email, purpose: 'register' } })
if (!otp.payload?.devCode) {
  console.error('DEV_MODE is off, so the probe cannot read the OTP. Run this against `wrangler dev`.')
  process.exit(2)
}
const registered = await call('/auth/register', {
  method: 'POST',
  body: { identifier: email, code: otp.payload.devCode, password }
})
report(registered.status === 200 && Boolean(registered.payload?.token), 'account registered')
const token = registered.payload?.token ?? ''
const userId = registered.payload?.user?.id ?? ''

// ---------------------------------------------------------------- unpaid account
const unpaid = await call('/me', { token })
report(unpaid.payload?.user?.plan == null, 'an unpaid account has no plan')
report(unpaid.payload?.user?.subscriptionUrl == null, 'an unpaid account gets no credential')

// ---------------------------------------------------------------- payment
const order = await call('/orders', { method: 'POST', token, body: { plan_id: 'p1' } })
const orderId = order.payload?.order?.id ?? ''
report(Boolean(orderId), 'order created')
const unpaidOrder = await call('/me', { token })
report(unpaidOrder.payload?.user?.subscriptionUrl == null, 'a pending order is not access')

const paid = await admin(`/admin/orders/${orderId}/paid`, { method: 'POST' })
report(paid.status === 200 && paid.payload?.alreadyPaid === false, 'admin marks the order paid')
const replay = await admin(`/admin/orders/${orderId}/paid`, { method: 'POST' })
report(replay.payload?.alreadyPaid === true, 'a paid order cannot be fulfilled twice')

const active = await call('/me', { token })
const plan = active.payload?.user?.plan
report(plan?.active === true && plan?.reason === 'active', 'paid account is active')
report(typeof active.payload?.user?.subscriptionUrl === 'string', 'paid account receives a credential')
const firstUuid = /^vless:\/\/([0-9a-f-]{36})@/.exec(active.payload?.user?.subscriptionUrl ?? '')?.[1] ?? ''

// ---------------------------------------------------------------- node sync
const list = await sync('/internal/subscriptions?limit=500')
const mine = (list.payload?.subscriptions ?? []).find((item) => item.userId === userId)
report(list.status === 200 && Boolean(mine), 'node can list subscriptions')
report(mine?.active === true && mine?.uuid === firstUuid, 'node receives the same active uuid')
report(mine?.trafficTotalBytes === plan?.trafficTotalBytes, 'node receives the quota')

const noToken = await call('/internal/subscriptions')
report(noToken.status === 401, 'subscription list needs the sync token')
const sessionAsSync = await call('/internal/subscriptions', { token })
report(sessionAsSync.status === 401, 'a user session cannot read the subscription list')
const usageWithoutToken = await call('/internal/usage', {
  method: 'POST',
  token,
  body: { entries: [{ user_id: userId, bytes: 1024 }] }
})
report(usageWithoutToken.status === 401, 'a user session cannot report traffic')
const forgedUsage = await call('/internal/usage', {
  method: 'POST',
  body: { entries: [{ user_id: userId, bytes: 1 }] }
})
report(forgedUsage.status === 401, 'traffic reporting needs the sync token')

// ---------------------------------------------------------------- usage metering
const usage = await sync('/internal/usage', {
  method: 'POST',
  body: { entries: [{ user_id: userId, bytes: 1048576 }] }
})
report(usage.status === 200 && usage.payload?.updated === 1, 'node reports traffic')
const metered = await call('/me', { token })
report(metered.payload?.user?.plan?.trafficUsedBytes === 1048576, 'reported traffic is counted once')

const duplicate = await sync('/internal/usage', {
  method: 'POST',
  body: {
    entries: [
      { user_id: userId, bytes: 512 },
      { user_id: userId, bytes: 512 }
    ]
  }
})
report(duplicate.status === 200, 'duplicate rows in one report are accepted')
const summed = await call('/me', { token })
report(
  summed.payload?.user?.plan?.trafficUsedBytes === 1048576 + 1024,
  'duplicate rows are summed, not overwritten'
)

// ---------------------------------------------------------------- quota exhaustion
const total = summed.payload?.user?.plan?.trafficTotalBytes ?? 0
const exhausted = await admin(`/admin/users/${userId}/traffic`, {
  method: 'POST',
  body: { used_bytes: total }
})
report(exhausted.status === 200, 'admin can set the used traffic')
const drained = await call('/me', { token })
report(drained.payload?.user?.plan?.active === false, 'exhausted plan is inactive')
report(
  drained.payload?.user?.plan?.reason === 'traffic_exhausted',
  'exhausted plan reports the reason'
)
report(drained.payload?.user?.subscriptionUrl == null, 'exhausted plan gets no credential')
const drainList = await sync('/internal/subscriptions?limit=500')
const drainedEntry = (drainList.payload?.subscriptions ?? []).find((item) => item.userId === userId)
report(
  drainedEntry?.active === false && drainedEntry?.reason === 'traffic_exhausted',
  'node is told to drop the exhausted uuid'
)

// ---------------------------------------------------------------- renewal
const renewed = await admin(`/admin/users/${userId}/plan`, { method: 'POST', body: { plan_id: 'p1' } })
report(renewed.status === 200, 'admin can grant a renewal')
const afterRenewal = await call('/me', { token })
report(afterRenewal.payload?.user?.plan?.active === true, 'renewal makes the account active again')
report(afterRenewal.payload?.user?.plan?.trafficUsedBytes === 0, 'renewal resets the traffic counter')

// ---------------------------------------------------------------- revocation
const beforeRevoke = (
  (await sync('/internal/subscriptions?limit=500')).payload?.subscriptions ?? []
).find((item) => item.userId === userId)
const revoked = await admin(`/admin/users/${userId}/revoke`, { method: 'POST' })
report(revoked.status === 200, 'admin can revoke a leaked configuration')
const afterRevoke = (
  (await sync('/internal/subscriptions?limit=500')).payload?.subscriptions ?? []
).find((item) => item.userId === userId)
report(
  Boolean(beforeRevoke?.uuid) && afterRevoke?.uuid !== beforeRevoke?.uuid,
  'revocation rotates the uuid'
)
const revokedSession = await call('/me', { token })
report(
  revokedSession.payload?.user?.subscriptionUrl?.includes(afterRevoke?.uuid ?? 'never'),
  'the app receives the replacement uuid'
)

// ---------------------------------------------------------------- block
const blocked = await admin(`/admin/users/${userId}/status`, { method: 'POST', body: { status: 'blocked' } })
report(blocked.status === 200, 'admin can block an account')
const blockedList = await sync('/internal/subscriptions?limit=500')
const blockedEntry = (blockedList.payload?.subscriptions ?? []).find((item) => item.userId === userId)
report(blockedEntry?.active === false && blockedEntry?.reason === 'blocked', 'node is told to drop the blocked uuid')
report(blockedEntry?.uuid !== afterRevoke?.uuid, 'blocking rotates the uuid as well')
const blockedMe = await call('/me', { token })
report(blockedMe.status === 403, 'a blocked account cannot read its account')

console.log(`\n${passes} passed, ${failures} failed`)
process.exit(failures === 0 ? 0 : 1)
