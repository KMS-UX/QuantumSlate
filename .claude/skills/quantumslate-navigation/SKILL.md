---
name: quantumslate-navigation
description: Locate code, docs and verified facts in the QuantumSlate Android dashboard without reading the tree. Use at the START of any QuantumSlate task - before opening a source file, before answering "where is X", "how does Y work", "is Z done", "how many modes/widgets/tests", and before building, testing or sideloading. Also use when a doc and the code seem to disagree, or when about to state a count, a status or a device behaviour.
---

# Navigating QuantumSlate

A ~24k-line Kotlin Android project with a long written history. Both are traps: the tree
is too big to read, and the history contains decisions that were later reversed. This
skill is the routing table that keeps both cheap and honest.

## Route the question before you touch a file

| The question | Go to | Never |
|---|---|---|
| Where is X? What declares Y? | `docs/CODEMAP.md` — grep it | Glob/read the tree |
| How does it fit together? | `docs/ARCHITECTURE.md` | Infer from file names |
| Why is it like this? Was it tried? | `docs/PROGRESS.md` — **grep for a date or feature** | Read it through |
| What is left? | `ROADMAP.md` | Trust its prose as current |
| Device steps for a change | `TESTING.md` | Invent steps |
| Original requirements | `docs/QuantumSlateBible_1.0.md` | Assume it was all built |
| Historical plans | `docs/archive/` | Treat as current |

```powershell
Select-String -Path docs/CODEMAP.md -Pattern 'Flight|aviationstack'
```

CODEMAP.md is generated from the source: every top-level public declaration, by file,
with line counts and per-file test counts. It is ~5k tokens and replaces reading 127
files. Open source only once it has named the file.

## Facts that are easy to get wrong here

- **Three shipping modes**, not four or five: Quantum Daily, QuantumEffect, Cosmic.
  `PreferencesManager.UiMode.shipping` decides. `MINIMALIST` and `DATA_DENSE` are retired
  and referenced by nothing.
- **Three pages per mode**, two columns on a tablet.
- **Weather is Open-Meteo and needs no key.** OpenWeatherMap was retired 2026-08-28.
- **Now Playing is a notification listener, not Spotify OAuth.** Removed 2026-09-13.
- **Flights** have two providers: AeroDataBox and aviationstack. Both need a key; they
  are the only features that do, besides model tiers.
- **Counts of tests or files**: read them from `docs/CODEMAP.md`, never from memory or
  from a prose doc.

## Before stating that something works

Separate the three claims, and only make the ones you earned:

1. **Compiles** — `./gradlew assembleDebug` returned 0, in this session.
2. **Tested** — `./gradlew testDebugUnitTest lintDebug` returned 0. Covers JVM logic only.
3. **Works on the device** — the user sideloaded the APK and reported back.

An emulator cannot settle notification-listener access, the screen saver on real docking
or charging, ComfyUI over the LAN, a local model over plain HTTP, or the performance
targets. Those live in `TESTING.md` step 16. Build the APK, name its path, hand the user
the rows that cover the change — do not assert device behaviour yourself.

## After changing declarations

```powershell
powershell -NoProfile -File tools/gen-codemap.ps1
```

Commit the regenerated `docs/CODEMAP.md` with the change. `-Check` exits 1 when it is
stale. A new directory needs a line in `tools/codemap-areas.txt`; the generator flags
areas it has no description for.

## When a doc contradicts the code

The code wins, and the doc is a bug — fix it in the same change rather than working
around it. This project spent three months with a README claiming four modes.
