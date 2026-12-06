# QuantumSlate

An Android tablet dashboard that displays ambient information — time, weather, calendar,
news, flights, the sky, device vitals and now-playing — across three swappable visual
modes, with a reactive mascot.

> **Status (2026-12-06): runs on a tablet.** 212 unit tests and 19 instrumented tests
> pass, lint is clean, and Round 2 was walked through on a physical device on 2026-09-14.
> What is verified and what is not is recorded in [docs/PROGRESS.md](docs/PROGRESS.md);
> what remains is in [ROADMAP.md](ROADMAP.md). Claims here are limited to things checked
> against the code or the device.

| I want to… | Read |
|---|---|
| Find where something lives in the code | [docs/CODEMAP.md](docs/CODEMAP.md) — generated, grep it |
| Understand how it fits together | [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) |
| Build it and get keys | [SETUP_GUIDE.md](SETUP_GUIDE.md) |
| Test it on a device | [TESTING.md](TESTING.md) |
| Know what is done and what is next | [docs/PROGRESS.md](docs/PROGRESS.md), [ROADMAP.md](ROADMAP.md) |
| Read the original brief | [docs/QuantumSlateBible_1.0.md](docs/QuantumSlateBible_1.0.md) |
| Work on this with Claude Code | [CLAUDE.md](CLAUDE.md) |

---

## What it does

**Three dashboard modes**, switched by horizontal swipe or by tapping the mode dots.
Each is three swipeable pages, two columns on a tablet:

| Mode | Character | Pages |
|---|---|---|
| **Quantum Daily** | 1950s front page — Playfair masthead, folio line, column rules | Front Page · Weather & Almanac · Reading Room |
| **QuantumEffect** | Pixel-art sci-fi HUD — scanlined panels, corner ticks, stat bars | Overview · Operations · Comms & Audio |
| **Cosmic** | The computed sky — zodiac wheel, moon phase, aspects | Sky · Readings & Day · Dispatches & Audio |

Minimalist and Data-Dense were retired on 2026-08-28: they differed in skin only, and
each extra mode multiplied where every widget and fix had to be wired. Their code is
still in the tree, unreferenced.

**Widgets:** Time & Date · Weather and air quality · Calendar · News (RSS/Atom) ·
Flight status · Now Playing · Day timeline · Device vitals · Photo frame ·
Morning Edition · Galactic Wire · Sky readings · Quantum Boy mascot.

**Written by a model, when you have one.** The Morning Edition and the Galactic Wire
compose the day's text through a chain — template, then a local model, then Gemini —
and the Wire's picture through another: pixel collage, then ComfyUI, then Gemini. With
no keys you still get text and a picture; Settings tells you which tier produced them
and why the others were skipped.

**Mascot.** Quantum Boy reacts to your data through a five-state mood engine
(happy / neutral / concerned / excited / sleepy). He is **static at rest** — a dashboard
is on display for hours, so he only animates when he has something to report.

**Offline.** Every widget renders from a Room cache and shows how stale it is. Nothing
requires a network connection to display.

**Also a screen saver.** A `DreamService` runs the dashboard while the tablet is docked
or charging.

---

## Requirements

- Android **7.0 (API 24)** or newer — built and tested against API 34
- Tablet or phone; layouts are tablet-oriented
- **JDK 17** and the Android SDK. Gradle 8.2 / AGP 8.2 do **not** support newer JDKs.

## Building

Create `local.properties` in the repo root (gitignored) pointing at your SDK:

```
sdk.dir=C:/Users/you/AppData/Local/Android/Sdk
```

```bash
./gradlew assembleDebug                      # APK → app/build/outputs/apk/debug/
./gradlew testDebugUnitTest lintDebug        # the checks that run without a device
```

---

## API keys

The app ships with **no keys**, and nothing here is needed to *launch* it. Keys are
entered in **Settings** (gear icon, top-right), stored in `EncryptedSharedPreferences`,
and redacted from network logs. See [SETUP_GUIDE.md](SETUP_GUIDE.md) for how to get each.

| Feature | Needs a key | Without one |
|---|---|---|
| Weather, air quality | No — Open-Meteo is keyless | Works |
| Calendar | No — `READ_CALENDAR`, reads calendars already on the device | Works once granted |
| News | No — add any RSS/Atom URL | Works |
| Now Playing | No — notification listener access | Works once granted |
| Sky, day timeline, device vitals, photos | No — computed or read on device | Works |
| Flights | **Yes** — AeroDataBox, or aviationstack | Widget stays empty |
| Morning Edition / Galactic Wire text | Only past the template tier | Template text |
| Wire picture | Only past the collage tier | Pixel collage |

---

## Update modes

| Mode | Cadence | Cost |
|---|---|---|
| Daily | Once, at a time you choose | Minimal |
| Ambient | Every 30 minutes | Moderate |
| Real-time | Every minute, foreground service | High — the notification says so |

Flights ignore all of this and follow `FlightPollingPolicy` instead: nothing while a
flight is far off, every 15 minutes from 3h before departure until 2h after arrival, and
nothing at all once landed. On a 100-request/month tier, minute-level polling would
exhaust the quota in under two hours.

---

## Known limitations

- **Performance targets unmeasured** — Bible §6 sets <100MB RAM, <2s cold start, 60fps.
  Measuring them needs `adb` on a device; see TESTING.md step 14. None are claimed.
- **One crash seen on physical hardware remains unreproduced.** See docs/PROGRESS.md.
- **ComfyUI has not been driven from the tablet** — only from the PC.
- **Certificate pinning is deliberately not implemented.** A provider rotating its
  certificate would brick the feature with no recovery short of a new APK.
- **Cleartext HTTP is scoped**, by `LocalCleartextGuard`, to private address ranges plus
  aviationstack's HTTP-only free tier. Every other host requires TLS.
- **One mascot character.** The spec asks for four; the art exists for one.
- **Reordering uses up/down buttons**, not drag-and-drop, so it does not fight the swipe
  gesture and works with TalkBack.

---

## Licence

Personal project. Quantum Boy artwork and the QuantumEffect palette come from the
author's own design systems.
