// End-to-end test of the manual card-to-card payment flow.
//
//   node test/payment.mjs --base http://127.0.0.1:8787 --admin-token "$ADMIN_TOKEN"
//
// Requires `wrangler dev` with DEV_MODE=1 (to read the registration OTP) and an R2 binding.
// It creates two accounts and changes their state, so it refuses non-loopback hosts.
import { randomUUID } from 'node:crypto'

const args = process.argv.slice(2)
const option = (name, fallback) => {
  const index = args.indexOf(`--${name}`)
  return index >= 0 ? args[index + 1] : fallback
}
const base = new URL(option('base', 'http://127.0.0.1:8787'))
const adminToken = option('admin-token', process.env.ADMIN_TOKEN ?? '')
const force = args.includes('--force')

if (!['127.0.0.1', 'localhost', '::1'].includes(base.hostname) && !force) {
  console.error(`Refusing to run against ${base.hostname}: pass --force if you own this server.`)
  process.exit(2)
}
if (!adminToken) {
  console.error('ADMIN_TOKEN is required (argument or environment).')
  process.exit(2)
}

const API = `${base.origin}/api/v1`
const probeIp = `198.19.${1 + Math.floor(Math.random() * 250)}.${1 + Math.floor(Math.random() * 250)}`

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
  const contentType = response.headers.get('content-type') ?? ''
  if (contentType.includes('application/json')) {
    try {
      payload = await response.json()
    } catch {
      payload = null
    }
  }
  return { status: response.status, payload, headers: response.headers, response }
}

const admin = (path, init = {}) => call(path, { ...init, headers: { 'x-admin-token': adminToken } })

const password = 'correct-horse-battery'
const email = `pay.${randomUUID().replace(/-/g, '').slice(0, 12)}@example.com`

async function register(identifier) {
  const otp = await call('/auth/otp/request', {
    method: 'POST',
    body: { identifier, purpose: 'register' }
  })
  if (!otp.payload?.devCode) {
    console.error('DEV_MODE is off, so the probe cannot read the OTP. Run this against `wrangler dev`.')
    process.exit(2)
  }
  const created = await call('/auth/register', {
    method: 'POST',
    body: { identifier, code: otp.payload.devCode, password }
  })
  return created.payload?.token ?? ''
}

// A JPEG only needs its signature for the server's sniffing check; the bytes are never decoded.
const fakeJpeg = new Uint8Array(2048)
fakeJpeg.set([0xff, 0xd8, 0xff, 0xe0, 0x00, 0x10, 0x4a, 0x46, 0x49, 0x46])
const fakePng = new Uint8Array(1024)
fakePng.set([0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a])

const token = await register(email)
report(Boolean(token), 'account registered')
const me = await call('/me', { token })
const userId = me.payload?.user?.id ?? ''
report(Boolean(userId), 'account id available')

// ---------------------------------------------------------------- card details
const anonymousInfo = await call('/payment/info')
report(anonymousInfo.status === 401, 'payment details need a signed-in user')

const info = await call('/payment/info', { token })
const cardNumber = info.payload?.payment?.card?.number ?? ''
report(info.status === 200 && /^\d{16}$/.test(cardNumber), 'card number is returned for a signed-in user')
report(Array.isArray(info.payload?.payment?.notes), 'payment notes are an array')
report(
  info.payload?.payment?.card?.holder === undefined || typeof info.payload?.payment?.card?.holder === 'string',
  'card holder is text or absent'
)

// ---------------------------------------------------------------- receipt upload
const order = await call('/orders', { method: 'POST', token, body: { plan_id: 'p1' } })
const orderId = order.payload?.order?.id ?? ''
report(Boolean(orderId) && order.payload?.order?.status === 'pending', 'order starts pending')
report(order.payload?.order?.hasReceipt === false, 'a new order has no receipt')

const notImage = await call(`/orders/${orderId}/receipt`, {
  method: 'POST',
  token,
  raw: 'this is not an image',
  headers: { 'content-type': 'text/plain' }
})
report(notImage.status === 415, 'a non-image receipt is refused', `HTTP ${notImage.status}`)

const svg = await call(`/orders/${orderId}/receipt`, {
  method: 'POST',
  token,
  raw: '<svg xmlns="http://www.w3.org/2000/svg"><script>alert(1)</script></svg>',
  headers: { 'content-type': 'image/svg+xml' }
})
report(svg.status === 415, 'an SVG is not accepted as a receipt', `HTTP ${svg.status}`)

const tooBig = new Uint8Array(3 * 1024 * 1024 + 1)
tooBig.set([0xff, 0xd8, 0xff])
const oversized = await call(`/orders/${orderId}/receipt`, {
  method: 'POST',
  token,
  raw: tooBig,
  headers: { 'content-type': 'image/jpeg' }
})
report(oversized.status === 413, 'an oversized receipt is refused', `HTTP ${oversized.status}`)

const uploaded = await call(`/orders/${orderId}/receipt`, {
  method: 'POST',
  token,
  raw: fakePng,
  headers: { 'content-type': 'image/png' }
})
report(uploaded.status === 200, 'a PNG receipt is accepted', `HTTP ${uploaded.status}`)
report(uploaded.payload?.order?.status === 'awaiting_review', 'an uploaded receipt moves the order to review')
report(uploaded.payload?.order?.hasReceipt === true, 'the uploaded order reports a receipt')
report(!JSON.stringify(uploaded.payload ?? {}).includes('receipts/'), 'the object key is not exposed to the user')

const status = await call(`/orders/${orderId}`, { token })
report(status.status === 200 && status.payload?.order?.status === 'awaiting_review', 'the user can read the order stage')
report(status.payload?.order?.reviewNote == null, 'no review note before a decision')

const pendingMe = await call('/me', { token })
report(pendingMe.payload?.user?.plan == null, 'an uploaded receipt is not access yet')
report(pendingMe.payload?.user?.openOrder?.id === orderId, 'the open order is available on the home payload')

// ---------------------------------------------------------------- isolation
const secondEmail = `pay2.${randomUUID().replace(/-/g, '').slice(0, 12)}@example.com`
const secondToken = await register(secondEmail)
report(Boolean(secondToken), 'second account registered')
const foreignStatus = await call(`/orders/${orderId}`, { token: secondToken })
report(foreignStatus.status === 404, "another account cannot read someone else's order")
const foreignUpload = await call(`/orders/${orderId}/receipt`, {
  method: 'POST',
  token: secondToken,
  raw: fakeJpeg,
  headers: { 'content-type': 'image/jpeg' }
})
report(foreignUpload.status === 404, "another account cannot upload to someone else's order")

// ---------------------------------------------------------------- admin review
const noAdmin = await call('/admin/orders?status=awaiting_review')
report(noAdmin.status === 401, 'the review list needs the admin token')
const wrongAdmin = await call('/admin/orders?status=awaiting_review', {
  headers: { 'x-admin-token': 'a'.repeat(64) }
})
report(wrongAdmin.status === 401, 'a wrong admin token is refused')

const list = await admin('/admin/orders?status=awaiting_review')
const listed = (list.payload?.orders ?? []).find((item) => item.id === orderId)
report(Boolean(listed), 'the admin list contains the uploaded order')
report(listed?.userMasked === me.payload?.user?.identifierMasked, 'the admin sees who sent the receipt')
report(listed?.hasReceipt === true, 'the admin list says a receipt exists')

const receiptAnonymous = await call(`/admin/orders/${orderId}/receipt`)
report(receiptAnonymous.status === 401, 'the receipt image needs the admin token')
const receipt = await admin(`/admin/orders/${orderId}/receipt`)
const receiptBytes = new Uint8Array(await receipt.response.arrayBuffer())
report(receipt.status === 200, 'the admin can fetch the receipt image')
report(receipt.headers.get('content-type') === 'image/png', 'the receipt keeps its sniffed content type')
report(receipt.headers.get('cache-control')?.includes('no-store') === true, 'the receipt is not cacheable')
report(receiptBytes.length === fakePng.length, 'the stored receipt bytes are returned unchanged')

const badLink = await admin(`/admin/orders/${orderId}/approve`, {
  method: 'POST',
  body: { subscription_url: 'javascript:alert(1)' }
})
report(badLink.status === 400, 'a javascript subscription link is refused', `HTTP ${badLink.status}`)
const plainHttp = await admin(`/admin/orders/${orderId}/approve`, {
  method: 'POST',
  body: { subscription_url: 'http://sub.example.com/abc' }
})
report(plainHttp.status === 400, 'a plain HTTP subscription link is refused', `HTTP ${plainHttp.status}`)
const otherUserApprove = await call(`/admin/orders/${orderId}/approve`, {
  method: 'POST',
  token,
  headers: { 'x-admin-token': token },
  body: { subscription_url: 'https://sub.example.com/abc' }
})
report(otherUserApprove.status === 401, 'a user session cannot approve an order')

const subscription = `https://sub.example.com/${randomUUID()}`
const approved = await admin(`/admin/orders/${orderId}/approve`, {
  method: 'POST',
  body: { subscription_url: subscription, note: 'تأیید شد' }
})
report(approved.status === 200, 'the admin can approve a reviewed order', `HTTP ${approved.status}`)
const replay = await admin(`/admin/orders/${orderId}/approve`, {
  method: 'POST',
  body: { subscription_url: subscription }
})
report(replay.status === 409, 'an approved order cannot be approved twice')

const active = await call('/me', { token })
report(active.payload?.user?.plan?.active === true, 'approval activates the plan')
report(active.payload?.user?.subscriptionUrl === subscription, 'the app receives the pasted subscription link')
report(active.payload?.user?.openOrder == null, 'an approved order is no longer open')

// ---------------------------------------------------------------- rejection and retry
const secondOrder = await call('/orders', { method: 'POST', token, body: { plan_id: 'p1' } })
const secondOrderId = secondOrder.payload?.order?.id ?? ''
await call(`/orders/${secondOrderId}/receipt`, {
  method: 'POST',
  token,
  raw: fakeJpeg,
  headers: { 'content-type': 'image/jpeg' }
})
const noReason = await admin(`/admin/orders/${secondOrderId}/reject`, { method: 'POST', body: {} })
report(noReason.status === 400, 'a rejection needs a reason', `HTTP ${noReason.status}`)
const rejected = await admin(`/admin/orders/${secondOrderId}/reject`, {
  method: 'POST',
  body: { note: 'مبلغ واریزی با سفارش یکسان نیست.' }
})
report(rejected.status === 200, 'the admin can reject a receipt')
const rejectedStatus = await call(`/orders/${secondOrderId}`, { token })
report(rejectedStatus.payload?.order?.status === 'rejected', 'the user sees the rejected stage')
report(
  rejectedStatus.payload?.order?.reviewNote === 'مبلغ واریزی با سفارش یکسان نیست.',
  'the rejection reason reaches the user'
)
const rejectedMe = await call('/me', { token })
report(rejectedMe.payload?.user?.openOrder?.status === 'rejected', 'a rejected order stays open for retry')
const retry = await call(`/orders/${secondOrderId}/receipt`, {
  method: 'POST',
  token,
  raw: fakeJpeg,
  headers: { 'content-type': 'image/jpeg' }
})
report(retry.status === 200 && retry.payload?.order?.status === 'awaiting_review', 'the user can resend a receipt')
report(retry.payload?.order?.reviewNote == null, 'a resend clears the previous review note')

// ---------------------------------------------------------------- panel
const panel = await fetch(`${base.origin}/admin`)
const html = await panel.text()
report(panel.status === 200 && html.includes('پنل پرداخت'), 'the admin panel is served')
report(panel.headers.get('content-security-policy')?.includes("default-src 'none'") === true, 'the panel has a CSP')
report(!html.includes(adminToken), 'the panel never embeds the admin token')

console.log(`\n${passes} passed, ${failures} failed`)
process.exit(failures === 0 ? 0 : 1)
