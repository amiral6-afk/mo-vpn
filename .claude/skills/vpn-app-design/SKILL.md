---
name: vpn-app-design
description: Design and review screens for a mobile VPN client (Android/Compose or other). Covers the connection state model, the one-tap connect control, server and location picking, live traffic and expiry data, trust-building details, and RTL/Persian layout. Use whenever the task touches a VPN home screen, connect button, server list, protocol or account card, connection status, or asks to make a VPN app clearer, calmer or more trustworthy.
---

# VPN App Design

A VPN client is a **glanceable utility tool**, not a content app. The user opens it to do one
thing: connect. Everything else must be readable in one second and stay out of the way.

Build on Material 3 (or the project's own theme) and keep its accessibility and component
behaviour. What reads as "cheap VPN app" is not Material's fault; it is noise, fake data, and a
layout with no focal point.

## The four questions the home screen must answer

Answer these on the first screen, without scrolling and without a tap:

1. **Am I protected right now?** Status must read in a second: colour, short label, button state.
2. **How do I connect or disconnect?** One large control, reachable by the thumb.
3. **Which location or server am I on?** The current server, plus a fast way to change it.
4. **Is the connection actually alive?** Real traffic, real delay, or an honest "not available".

If any answer needs a second screen, the home screen is wrong.

## State model

Design for every state, not just connected:

- `Disconnected` — neutral surface, single accent action.
- `Connecting` / `Disconnecting` — the control shows progress; the label says the action in
  progress. Never show a fake elapsed timer.
- `Connected` — the only state that earns a strong accent fill, plus the server and live data.
- `Error` — a short cause and a retry action. Never leave a spinner forever.
- `Blocked` — VPN permission missing, always-on conflict, or no server. Say which, and offer the
  exact fix.

One hero control per screen. Do not add a second big button next to it.

## Data honesty (hard rules)

- Show traffic and expiry only from the source that owns them (the subscription or account
  payload). If the value cannot be read, show an explicit "unavailable" line. Never fall back to
  a plan date or a rounded guess.
- Never invent speed, ping, country, or session time to fill a slot.
- A latency figure is a measurement, not decoration: keep it near the server it belongs to.

## Layout contract

- **Hero block** (top third of the content): status label, one connect control, current server.
- **Data strip** (one line): traffic used / quota, expiry or days left. Tabular figures so digits
  do not jitter.
- **Server list** (secondary): the same row shape for every server, one line for the name, one
  muted line for protocol and address, delay on the trailing edge. Selected row is a fill change,
  not a colour change alone.
- **Account, order and messages** live under their own section or screen; banners must not push
  the connect control out of the thumb zone.
- Keep repeated gaps on one scale (4/8/12/16/24) and alternate dense and airy blocks.

## Colour, type, shape, motion

- Accent (`primary`) is for the primary action and the connected state only. Error has its own
  role. Most of the screen stays neutral so the accent keeps its meaning.
- Give the page and the cards different luminances; a flat page with white cards on white is the
  most common "generic" tell in light mode.
- Vary radii by role: hero container softer, list rows crisper, chips crispest.
- Motion budget: one orchestrated moment (the connect transition). State changes ease instead of
  snapping; nothing loops in the background. Respect the system "remove animations" setting.
- Contrast must pass in both themes; never signal state by colour alone — pair it with a label.

## Trust details

Security-sensitive UI must look honest, not dramatic. Spend effort on: the exact reason a
connection failed, what is proxied, what a permission prompt will do, and a plain-language
description of the plan. Do not use shield clip-art, radar sweeps, or fake "threat blocked"
counters.

## RTL and Persian

- Test every screen in RTL. Numbers, addresses, and protocol names stay LTR inside an RTL line.
- Mixed-direction rows: put the label on the reading edge and the figure on the opposite edge, so
  both stay scannable.
- Persian body text at normal weight; avoid bold paragraphs and letter-spaced caps.
- Long localized strings wrap; never hardcode a width that only fits English.

## Review checklist

Before calling a VPN screen done:

- [ ] All four questions answered above the fold.
- [ ] Every connection state, plus error and blocked, has a designed look and copy.
- [ ] The hero control is the only accent-filled element when connected.
- [ ] Traffic and expiry come from the real source, or state that they are unavailable.
- [ ] Digits use tabular figures; dates and numbers align in both directions.
- [ ] One row shape for servers; selection is not colour-only.
- [ ] Both themes checked; contrast and 48dp touch targets hold.
- [ ] Long Persian strings and RTL screenshots checked.

## Related skills in this folder

- `../android-compose-design/` — Compose theming, composition and motion for Android.
- `../mobile-app-ui-design/` — general mobile UX process and industry conventions.
