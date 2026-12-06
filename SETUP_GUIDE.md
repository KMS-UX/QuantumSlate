# QuantumSlate — Setup Guide

How to get the app building, and how to obtain each API key. Nothing here is required to
*launch* the app — Time & Date works with no configuration — but every network widget stays
empty until its key is entered.

---

## 1. Build the app

**Prerequisites:** JDK 17, Android SDK with platform 34, and a device or emulator on API 24+.

```bash
git clone <your-repo-url>
cd QuantumSlate
```

Create `local.properties` in the repo root (gitignored):

```
sdk.dir=C:/Users/you/AppData/Local/Android/Sdk
```

Use forward slashes, or escape backslashes as `\\`. A single backslash is a Java properties
escape character and will produce a confusing "SDK location not found" failure.

```bash
./gradlew assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

If `./gradlew` picks the wrong JDK, set `JAVA_HOME` to a JDK 17 install for the command.
Gradle 8.2 and AGP 8.2 do not support newer JDKs.

---

## 2. Where settings live

Tap the **gear icon, top-right** on any dashboard mode. All keys are stored in
`EncryptedSharedPreferences` and are redacted from network logs.

---

## 3. Weather — Open-Meteo (no key)

**Nothing to sign up for.** Open-Meteo needs no key, and it carries the hourly, daily, UV
and air-quality fields the day timeline uses. The OpenWeatherMap key was retired on
2026-08-28 along with its DTO.

Set the location in the weather card: **Device location** (falls back to the city below when
location is unavailable) or **City only** (never uses location).

Open-Meteo is CC BY 4.0 — the attribution line in the weather card must stay.

---

## 4. Flights — AeroDataBox or aviationstack

Two providers are implemented; either one is enough. Pick in the flights card.

| | aviationstack | AeroDataBox |
|---|---|---|
| Free allowance | 100 lookups/month | ~200 lookups/month (400 units, 2 per lookup) |
| Transport | **HTTP only** | HTTPS |
| Detail | Status and times | Gates, terminals, revised times |
| Sign-up | <https://aviationstack.com/signup/free> | Free, personal use |

### aviationstack

1. Sign up at <https://aviationstack.com/signup/free>
2. Copy the **API Access Key** from your dashboard
3. Paste it into **Settings → API Configuration → Flight API Key**
4. Add a flight from any dashboard: tap **+** on the flight widget and enter an IATA flight
   number such as `BA2490`

### Understand the free tier before you test

| | |
|---|---|
| Requests | **100 per month** |
| Transport | **HTTP only** — HTTPS is a paid feature |

Two consequences:

- The app permits cleartext **only** for `api.aviationstack.com`, via
  `res/xml/network_security_config.xml`. Every other host still requires TLS. Delete that
  block if you upgrade to a paid plan.
- The app counts your requests locally and holds back a 5-request reserve, so it stops
  before aviationstack does. The QuantumEffect mode shows the remaining budget as a meter.
  When the budget runs out the widget serves cached data rather than erroring.

Flights are polled adaptively — nothing while a flight is days away, every 15 minutes near
departure, nothing once landed. A whole flight costs roughly 20 requests.

**Switching providers** is a new `FlightDataSource` implementation plus one binding in
`di/RepositoryModule.kt`. Nothing else changes.

---

## 5. Now Playing — notification listener (no key)

Spotify OAuth was removed on 2026-09-13: Spotify stopped accepting app-scheme redirects, and
a registered app, a client ID and a redirect URI were a lot of setup for one widget.

The app now reads whatever **media session** is active, so any player works — Spotify, a
podcast app, a radio stream — and there is nothing to register.

Grant **notification listener access** from the now-playing card in Settings, or under
**Android Settings → Apps → Special app access → Notification access**. Android offers no
way for an app to request this in a dialog, so the card deep-links you there.

---

## 5b. Written text and pictures — optional

The Morning Edition and the Galactic Wire work with **no key at all**: a template writes the
text and a pixel collage draws the picture. Keys only buy you better tiers.

**Text** — chain order is template → local model → Gemini:

- *Local model:* enter its address in **Cosmic insight**. Plain HTTP is allowed for private
  address ranges only (`LocalCleartextGuard`).
- *Gemini:* paste a key in **Cosmic insight**.

**Pictures** — chain order is pixel collage → ComfyUI → Gemini, in **Galactic Wire
pictures**:

- *ComfyUI:* start it on your PC with `--listen`, then enter `http://<PC address>:8188`.
- *Gemini images:* about US$0.04 per picture billed to your Gemini key — Google has no free
  image tier. Used only when the PC is unavailable.

Each card reports which tier produced today's output and why the others were skipped.

---

## 6. Calendar

No account setup. The app reads calendars already synced to the device — including Google
ones — through Android's `CalendarContract`.

The calendar widget shows a **Grant access** button on first run. Accepting the system
prompt is all that is required. If you decline and change your mind, grant it under
**Android Settings → Apps → QuantumSlate → Permissions → Calendar**.

---

## 7. News

No key. Tap **+** on the news widget and paste any RSS or Atom feed URL. It must start with
`https://` — cleartext is allowed only for private address ranges and aviationstack's
HTTP-only tier.

Example: `https://feeds.bbci.co.uk/news/rss.xml`

---

## 8. Update frequency

**Settings → Updates**:

- **Daily** — one sync at your chosen time. Lowest battery.
- **Ambient** — every 30 minutes.
- **Real-time** — every minute via a foreground service. A permanent notification appears
  stating the battery cost. Flights are excluded from this loop to protect your quota.

---

## Troubleshooting

| Symptom | Cause |
|---|---|
| Weather empty | No key is involved — check the location setting and the card's status line |
| Flight widget empty with a valid key | Monthly budget exhausted, or the flight number is not currently in aviationstack's data |
| Now Playing empty while music is playing | Notification listener access not granted |
| Morning Edition / Wire says "offline" | No model key or local model reachable — expected; the template tier wrote it |
| ComfyUI unreachable from the tablet | ComfyUI not started with `--listen`, or the PC address is not a private-range address |
| Calendar always empty | Permission not granted, or there are genuinely no events in the next 7 days |
| News widget empty | No feeds added, or the URL is not `https://` |
| Everything empty on a fresh install | Expected — no keys ship with the app |
