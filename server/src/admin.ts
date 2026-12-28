/**
 * Owner panel for the manual card-to-card flow.
 *
 * It is a static shell without secrets. The admin token is pasted once, kept in
 * `sessionStorage` (never a cookie, URL or localStorage) and sent as `x-admin-token` on every
 * request. All dynamic values are written with `textContent`, so a review note cannot inject
 * markup into the panel.
 */
export const ADMIN_PANEL_HTML = `<!doctype html>
<html lang="fa" dir="rtl">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<meta name="robots" content="noindex, nofollow">
<title>پنل پرداخت MO VPN</title>
<style>
:root {
  --bg: #070d18;
  --panel: #101a2c;
  --panel-2: #16233a;
  --line: #25344f;
  --ink: #eef4ff;
  --muted: #93a4c2;
  --teal: #2dd4bf;
  --teal-deep: #0f766e;
  --amber: #fbbf24;
  --red: #f87171;
  --green: #34d399;
}
* { box-sizing: border-box; }
html, body { margin: 0; padding: 0; }
body {
  min-height: 100vh;
  background:
    radial-gradient(1100px 600px at 15% -10%, rgba(45, 212, 191, .16), transparent 60%),
    radial-gradient(900px 500px at 95% 0%, rgba(251, 191, 36, .10), transparent 55%),
    var(--bg);
  color: var(--ink);
  font-family: Vazirmatn, "Segoe UI", Tahoma, sans-serif;
  line-height: 1.7;
}
button, input, textarea { font: inherit; }
button { cursor: pointer; }
.top {
  display: flex; flex-wrap: wrap; gap: 16px; align-items: center; justify-content: space-between;
  max-width: 1080px; margin: 0 auto; padding: 28px 20px 12px;
}
.brand { display: flex; align-items: center; gap: 14px; }
.logo {
  width: 52px; height: 52px; border-radius: 16px; display: grid; place-items: center;
  font-weight: 800; letter-spacing: .5px; color: #06231f;
  background: linear-gradient(135deg, var(--teal), #5eead4);
  box-shadow: 0 10px 30px rgba(45, 212, 191, .35);
}
h1 { font-size: 20px; margin: 0; }
.sub { margin: 2px 0 0; color: var(--muted); font-size: 13px; }
.actions { display: flex; gap: 10px; }
.btn {
  border: 1px solid var(--line); background: var(--panel); color: var(--ink);
  border-radius: 12px; padding: 9px 16px; transition: .2s;
}
.btn:hover { border-color: var(--teal); color: var(--teal); }
.btn.primary {
  background: linear-gradient(135deg, var(--teal-deep), #14b8a6);
  border-color: transparent; color: #fff; font-weight: 700;
}
.btn.primary:hover { filter: brightness(1.08); color: #fff; }
.btn.danger { color: var(--red); border-color: rgba(248, 113, 113, .45); }
.btn.ghost { background: transparent; }
.tabs {
  display: flex; flex-wrap: wrap; gap: 8px; max-width: 1080px; margin: 8px auto 0; padding: 0 20px;
}
.tab {
  border: 1px solid var(--line); background: transparent; color: var(--muted);
  border-radius: 999px; padding: 7px 15px; font-size: 13px;
}
.tab[aria-selected="true"] { background: rgba(45, 212, 191, .14); color: var(--teal); border-color: var(--teal); }
main { max-width: 1080px; margin: 0 auto; padding: 20px; display: grid; gap: 16px; }
.gate {
  max-width: 460px; margin: 10vh auto; padding: 26px; border-radius: 22px;
  background: linear-gradient(180deg, rgba(22, 35, 58, .95), rgba(16, 26, 44, .95));
  border: 1px solid var(--line); box-shadow: 0 30px 80px rgba(0, 0, 0, .45);
}
.gate h2 { margin: 0 0 6px; font-size: 19px; }
.gate p { color: var(--muted); font-size: 13px; margin: 0 0 18px; }
label { display: block; font-size: 13px; color: var(--muted); margin-bottom: 6px; }
input[type="password"], input[type="text"], textarea {
  width: 100%; border-radius: 12px; border: 1px solid var(--line);
  background: #0b1424; color: var(--ink); padding: 11px 13px; outline: none; direction: ltr;
}
textarea { direction: rtl; resize: vertical; min-height: 64px; }
input:focus, textarea:focus { border-color: var(--teal); box-shadow: 0 0 0 3px rgba(45, 212, 191, .16); }
.invalid { border-color: var(--red) !important; }
.order {
  border-radius: 20px; border: 1px solid var(--line);
  background: linear-gradient(180deg, rgba(22, 35, 58, .92), rgba(16, 26, 44, .92));
  padding: 20px; display: grid; gap: 14px;
  box-shadow: 0 18px 50px rgba(0, 0, 0, .28);
}
.order-head { display: flex; flex-wrap: wrap; gap: 10px; align-items: center; justify-content: space-between; }
.who { font-weight: 700; font-size: 15px; }
.meta { color: var(--muted); font-size: 13px; }
.chip { border-radius: 999px; padding: 4px 12px; font-size: 12px; font-weight: 700; }
.chip.awaiting_review { background: rgba(251, 191, 36, .14); color: var(--amber); }
.chip.pending { background: rgba(147, 164, 194, .14); color: var(--muted); }
.chip.paid { background: rgba(52, 211, 153, .14); color: var(--green); }
.chip.rejected { background: rgba(248, 113, 113, .14); color: var(--red); }
.grid { display: grid; gap: 10px; grid-template-columns: repeat(auto-fit, minmax(190px, 1fr)); }
.kv { background: rgba(11, 20, 36, .65); border: 1px solid var(--line); border-radius: 12px; padding: 10px 12px; }
.kv span { display: block; color: var(--muted); font-size: 12px; }
.kv strong { font-size: 14px; overflow-wrap: anywhere; }
.receipt-wrap { display: none; }
.receipt-wrap.open { display: block; }
.receipt {
  width: 100%; max-height: 520px; object-fit: contain; border-radius: 14px;
  border: 1px solid var(--line); background: #050a12;
}
.split { display: grid; gap: 12px; grid-template-columns: 1fr 1fr; }
@media (max-width: 720px) { .split { grid-template-columns: 1fr; } }
.row-actions { display: flex; flex-wrap: wrap; gap: 10px; }
.note-box { border-right: 3px solid var(--amber); padding: 8px 12px; background: rgba(251, 191, 36, .08); border-radius: 8px; font-size: 13px; }
.empty { text-align: center; color: var(--muted); padding: 60px 20px; border: 1px dashed var(--line); border-radius: 20px; }
.spinner {
  width: 18px; height: 18px; border-radius: 50%; display: inline-block; vertical-align: -3px;
  border: 2px solid rgba(255,255,255,.3); border-top-color: #fff; animation: spin .8s linear infinite;
}
@keyframes spin { to { transform: rotate(360deg); } }
.toast {
  position: fixed; inset-inline: 0; bottom: 22px; margin: auto; width: fit-content; max-width: 90vw;
  background: #0b1424; border: 1px solid var(--line); border-radius: 14px; padding: 11px 18px;
  color: var(--ink); box-shadow: 0 16px 40px rgba(0,0,0,.5); opacity: 0; transform: translateY(12px);
  transition: .25s; pointer-events: none;
}
.toast.show { opacity: 1; transform: translateY(0); }
.toast.error { border-color: var(--red); color: #ffd9d6; }
.hidden { display: none !important; }
</style>
</head>
<body>

<section id="gate" class="gate hidden">
  <h2>ورود به پنل پرداخت</h2>
  <p>توکن مدیریت را وارد کنید. توکن فقط در حافظه‌ی همین تب می‌ماند و در آدرس یا حافظه‌ی دائمی ذخیره نمی‌شود.</p>
  <form id="token-form">
    <label for="token">ADMIN_TOKEN</label>
    <input id="token" type="password" autocomplete="off" spellcheck="false" required>
    <div style="height:14px"></div>
    <button class="btn primary" style="width:100%" type="submit">ورود</button>
  </form>
</section>

<div id="app" class="hidden">
  <header class="top">
    <div class="brand">
      <div class="logo">MO</div>
      <div>
        <h1>پنل پرداخت MO VPN</h1>
        <p class="sub">رسید کارت‌به‌کارت را ببینید، لینک ساب را وارد کنید و پرداخت را تأیید کنید.</p>
      </div>
    </div>
    <div class="actions">
      <button id="refresh" class="btn ghost" type="button">به‌روزرسانی</button>
      <button id="logout" class="btn ghost" type="button">خروج</button>
    </div>
  </header>

  <nav class="tabs" role="tablist" aria-label="وضعیت سفارش‌ها">
    <button class="tab" data-status="awaiting_review" role="tab" aria-selected="true">در انتظار بررسی</button>
    <button class="tab" data-status="pending" role="tab" aria-selected="false">در انتظار رسید</button>
    <button class="tab" data-status="rejected" role="tab" aria-selected="false">ردشده</button>
    <button class="tab" data-status="paid" role="tab" aria-selected="false">پرداخت‌شده</button>
  </nav>

  <main id="list" aria-live="polite"></main>
</div>

<div id="toast" class="toast" role="status" aria-live="polite"></div>

<script>
(function () {
  'use strict';

  var KEY = 'mo_admin_token';
  var labels = {
    awaiting_review: 'در انتظار بررسی',
    pending: 'در انتظار رسید',
    rejected: 'ردشده',
    paid: 'پرداخت‌شده',
    cancelled: 'لغو‌شده'
  };
  var state = { token: '', status: 'awaiting_review', orders: [], loading: false };
  var gate = document.getElementById('gate');
  var app = document.getElementById('app');
  var list = document.getElementById('list');
  var toastEl = document.getElementById('toast');
  var toastTimer = null;

  function el(tag, className, text) {
    var node = document.createElement(tag);
    if (className) node.className = className;
    if (text !== undefined && text !== null) node.textContent = String(text);
    return node;
  }

  function toast(message, error) {
    toastEl.textContent = message;
    toastEl.className = 'toast show' + (error ? ' error' : '');
    if (toastTimer) clearTimeout(toastTimer);
    toastTimer = setTimeout(function () { toastEl.className = 'toast'; }, 4200);
  }

  function money(value, currency) {
    var n = Number(value || 0);
    var text;
    try { text = n.toLocaleString('fa-IR'); } catch (e) { text = String(n); }
    return text + ' ' + (currency || '');
  }

  function when(seconds) {
    if (!seconds) return '—';
    try { return new Date(seconds * 1000).toLocaleString('fa-IR'); }
    catch (e) { return String(seconds); }
  }

  function readToken() {
    try { return sessionStorage.getItem(KEY) || ''; } catch (e) { return ''; }
  }

  function writeToken(value) {
    try {
      if (value) sessionStorage.setItem(KEY, value);
      else sessionStorage.removeItem(KEY);
    } catch (e) { /* storage disabled: the token stays in memory only */ }
  }

  function showGate() {
    state.token = '';
    app.classList.add('hidden');
    gate.classList.remove('hidden');
    var input = document.getElementById('token');
    input.value = '';
    setTimeout(function () { input.focus(); }, 30);
  }

  function showApp() {
    gate.classList.add('hidden');
    app.classList.remove('hidden');
    load();
  }

  function logout() {
    writeToken('');
    state.token = '';
    state.orders = [];
    list.textContent = '';
    showGate();
  }

  async function api(path, options) {
    var init = options || {};
    init.headers = Object.assign({ 'x-admin-token': state.token }, init.headers || {});
    var response = await fetch('/api/v1' + path, init);
    if (response.status === 401) {
      logout();
      toast('توکن مدیریت نامعتبر است.', true);
      throw new Error('unauthorized');
    }
    var payload = {};
    try { payload = await response.json(); } catch (e) { payload = {}; }
    if (!response.ok) {
      var message = payload && payload.error && payload.error.message;
      throw new Error(message || ('خطای سرور: ' + response.status));
    }
    return payload;
  }

  function setTab(status) {
    state.status = status;
    var tabs = document.querySelectorAll('.tab');
    for (var i = 0; i < tabs.length; i++) {
      tabs[i].setAttribute('aria-selected', tabs[i].getAttribute('data-status') === status ? 'true' : 'false');
    }
    load();
  }

  async function load() {
    if (state.loading) return;
    state.loading = true;
    list.textContent = '';
    var busy = el('div', 'empty');
    busy.appendChild(el('span', 'spinner'));
    busy.appendChild(document.createTextNode('  در حال بارگذاری…'));
    list.appendChild(busy);
    try {
      var data = await api('/admin/orders?status=' + encodeURIComponent(state.status));
      state.orders = Array.isArray(data.orders) ? data.orders : [];
      render();
    } catch (error) {
      if (error && error.message !== 'unauthorized') {
        list.textContent = '';
        list.appendChild(el('div', 'empty', error.message));
        toast(error.message, true);
      }
    } finally {
      state.loading = false;
    }
  }

  function render() {
    list.textContent = '';
    if (!state.orders.length) {
      list.appendChild(el('div', 'empty', 'در این وضعیت سفارشی وجود ندارد.'));
      return;
    }
    state.orders.forEach(function (order) {
      list.appendChild(renderOrder(order));
    });
  }

  function renderOrder(order) {
    var card = el('article', 'order');

    var head = el('div', 'order-head');
    var who = el('div');
    who.appendChild(el('div', 'who', order.userMasked || 'کاربر'));
    who.appendChild(el('div', 'meta', (order.planName || order.planId || 'پلن') + ' · ' + money(order.amount, order.currency)));
    head.appendChild(who);
    var chip = el('span', 'chip ' + order.status, labels[order.status] || order.status);
    head.appendChild(chip);
    card.appendChild(head);

    var grid = el('div', 'grid');
    grid.appendChild(kv('شناسه سفارش', order.id));
    grid.appendChild(kv('تاریخ ایجاد', when(order.createdAt)));
    grid.appendChild(kv('رسید', order.hasReceipt ? 'ارسال شده' : 'ارسال نشده'));
    if (order.reviewedAt) grid.appendChild(kv('زمان بررسی', when(order.reviewedAt)));
    card.appendChild(grid);

    if (order.reviewNote) {
      card.appendChild(el('div', 'note-box', 'یادداشت بررسی: ' + order.reviewNote));
    }

    if (order.hasReceipt) {
      var wrap = el('div', 'receipt-wrap');
      var image = el('img', 'receipt');
      image.alt = 'رسید تراکنش سفارش ' + order.id;
      image.loading = 'lazy';
      wrap.appendChild(image);
      card.appendChild(wrap);

      var view = el('button', 'btn', 'نمایش رسید');
      view.type = 'button';
      view.addEventListener('click', function () {
        if (wrap.classList.contains('open')) {
          wrap.classList.remove('open');
          view.textContent = 'نمایش رسید';
          return;
        }
        view.disabled = true;
        view.textContent = 'در حال دریافت…';
        fetch('/api/v1/admin/orders/' + encodeURIComponent(order.id) + '/receipt', {
          headers: { 'x-admin-token': state.token }
        }).then(function (response) {
          if (response.status === 401) { logout(); throw new Error('توکن مدیریت نامعتبر است.'); }
          if (!response.ok) throw new Error('دریافت رسید ممکن نشد.');
          return response.blob();
        }).then(function (blob) {
          if (image.src) URL.revokeObjectURL(image.src);
          image.src = URL.createObjectURL(blob);
          wrap.classList.add('open');
          view.textContent = 'پنهان کردن رسید';
        }).catch(function (error) {
          toast(error.message || 'دریافت رسید ممکن نشد.', true);
          view.textContent = 'نمایش رسید';
        }).finally(function () {
          view.disabled = false;
        });
      });
      card.appendChild(view);
    }

    if (order.status === 'awaiting_review') {
      card.appendChild(buildReviewForm(order));
    }
    return card;
  }

  function kv(label, value) {
    var box = el('div', 'kv');
    box.appendChild(el('span', null, label));
    box.appendChild(el('strong', null, value));
    return box;
  }

  function buildReviewForm(order) {
    var form = el('div', 'split');

    var approve = el('div');
    approve.appendChild(el('label', null, 'لینک ساب‌اسکریپشن (vless:// یا https://)'));
    var link = el('input');
    link.type = 'text';
    link.placeholder = 'vless://…';
    link.autocomplete = 'off';
    link.spellcheck = false;
    approve.appendChild(link);
    var approveNote = el('textarea');
    approveNote.placeholder = 'یادداشت اختیاری برای کاربر…';
    approveNote.maxLength = 300;
    var noteLabel = el('label', null, 'یادداشت تأیید (اختیاری)');
    noteLabel.style.marginTop = '8px';
    approve.appendChild(noteLabel);
    approve.appendChild(approveNote);
    var approveRow = el('div', 'row-actions');
    approveRow.style.marginTop = '10px';
    var approveButton = el('button', 'btn primary', 'تأیید پرداخت');
    approveButton.type = 'button';
    approveRow.appendChild(approveButton);
    approve.appendChild(approveRow);

    var reject = el('div');
    reject.appendChild(el('label', null, 'دلیل رد رسید (برای کاربر نمایش داده می‌شود)'));
    var rejectNote = el('textarea');
    rejectNote.placeholder = 'مثلاً: مبلغ واریزی با سفارش یکسان نیست.';
    rejectNote.maxLength = 300;
    reject.appendChild(rejectNote);
    var rejectRow = el('div', 'row-actions');
    rejectRow.style.marginTop = '10px';
    var rejectButton = el('button', 'btn danger', 'رد رسید');
    rejectButton.type = 'button';
    rejectRow.appendChild(rejectButton);
    reject.appendChild(rejectRow);

    approveButton.addEventListener('click', async function () {
      var value = link.value.trim();
      if (!value) {
        link.classList.add('invalid');
        link.focus();
        toast('لینک ساب‌اسکریپشن را وارد کنید.', true);
        return;
      }
      link.classList.remove('invalid');
      approveButton.disabled = true;
      rejectButton.disabled = true;
      var previous = approveButton.textContent;
      approveButton.textContent = 'در حال تأیید…';
      try {
        await api('/admin/orders/' + encodeURIComponent(order.id) + '/approve', {
          method: 'POST',
          headers: { 'content-type': 'application/json' },
          body: JSON.stringify({ subscription_url: value, note: approveNote.value.trim() || null })
        });
        toast('پرداخت تأیید شد و پلن فعال شد.');
        await load();
      } catch (error) {
        if (error && error.message !== 'unauthorized') toast(error.message, true);
        approveButton.textContent = previous;
        approveButton.disabled = false;
        rejectButton.disabled = false;
      }
    });

    rejectButton.addEventListener('click', async function () {
      var value = rejectNote.value.trim();
      if (!value) {
        rejectNote.classList.add('invalid');
        rejectNote.focus();
        toast('دلیل رد را بنویسید تا کاربر بداند چه کاری انجام دهد.', true);
        return;
      }
      rejectNote.classList.remove('invalid');
      approveButton.disabled = true;
      rejectButton.disabled = true;
      var previous = rejectButton.textContent;
      rejectButton.textContent = 'در حال ثبت…';
      try {
        await api('/admin/orders/' + encodeURIComponent(order.id) + '/reject', {
          method: 'POST',
          headers: { 'content-type': 'application/json' },
          body: JSON.stringify({ note: value })
        });
        toast('رسید رد شد و یادداشت برای کاربر ثبت شد.');
        await load();
      } catch (error) {
        if (error && error.message !== 'unauthorized') toast(error.message, true);
        rejectButton.textContent = previous;
        approveButton.disabled = false;
        rejectButton.disabled = false;
      }
    });

    form.appendChild(approve);
    form.appendChild(reject);
    return form;
  }

  document.getElementById('token-form').addEventListener('submit', function (event) {
    event.preventDefault();
    var value = document.getElementById('token').value.trim();
    if (!value) return;
    state.token = value;
    writeToken(value);
    showApp();
  });

  document.getElementById('refresh').addEventListener('click', function () { load(); });
  document.getElementById('logout').addEventListener('click', logout);

  var tabs = document.querySelectorAll('.tab');
  for (var i = 0; i < tabs.length; i++) {
    tabs[i].addEventListener('click', function (event) {
      setTab(event.currentTarget.getAttribute('data-status'));
    });
  }

  state.token = readToken();
  if (state.token) showApp();
  else showGate();
})();
</script>
</body>
</html>`
