# MERGE_PLAN — CosmicDaily → QuantumSlate

> **ARCHIVED 2026-12-06. Historical.** Phases I–N landed; see
> [../PROGRESS.md](../PROGRESS.md). Kept for the provenance section and the
> port/discard reasoning.

**Created:** 2026-08-30
**Governing spec:** `docs/QuantumSlateBible_1.0.md` (CosmicDaily was generated from the same
master prompt — see Provenance below)
**Predecessor:** [ROADMAP.md](../../ROADMAP.md), phases A–H
**Status:** Phases I, J, K, L, M and N implemented 2026-08-31; first device round 2026-09-05.
Phase J4 deferred and Phase O outstanding — see "Delivered" at the end of this document.
123 unit tests pass, lint is clean, `assembleDebug` produces an APK, and the cosmic mode has
been driven end to end on an emulator. One crash reported on physical hardware remains
unreproduced — see `docs/PROGRESS.md`.

---

## Provenance

`CosmicDaily/CosmicDaily.md` is not a CosmicDaily design document. It is the original
"SlateDashboard" master prompt — section for section the same file as
`docs/QuantumSlateBible_1.0.md`, differing only in the project name and some escaped-markdown
artefacts from a paste. Its closing section instructs the reader to hand it to Google AI
Studio *and* to Claude Code.

So the two repositories are two builds of one spec. QuantumSlate is the Claude Code branch;
CosmicDaily is the AI Studio branch. AI Studio reinterpreted the brief — flights became
launch missions, Spotify became cosmic audio, news became space news — producing a themed
sibling rather than a rival implementation.

**That reinterpretation is the thing worth keeping.** The code underneath it mostly is not.

---

## What is actually being merged

| From CosmicDaily | Disposition |
|---|---|
| `CelestialZodiacWheel.kt` (370 LOC) | **Port.** Takes `List<PlanetaryPosition>` — already data-driven |
| `MoonPhaseVisualizer.kt` (262 LOC) | **Port.** Takes `MoonInfo` — already data-driven |
| `HoroscopeDetailDialog.kt`, `SpaceImageViewerDialog.kt` | **Port.** Presentational |
| `GeminiOracleDialog.kt` | **Port**, renamed `OracleDialog`, made provider-agnostic |
| 8 pure functions in `CosmicRepository` | **Port.** Real, tested logic |
| 5 of 13 cases in `CosmicCalculationsTest` | **Port.** The other 8 assert frozen literals back at themselves — delete |
| The *cosmic vocabulary* (launch missions, cosmic audio, space dispatches) | **Port as a presentation lens** — see §2 |
| `getAstrologicalPlanets` / `getMoonData` / `getAstrologicalAspects` / `getAllHoroscopes` | **Discard.** Frozen literals — see below |
| `getDefaultSpaceImages` / `getDefaultNews` / `getDefaultMissions` | **Discard.** Mock data |
| The 3 CosmicDaily dashboards, `MainActivity`, theme, ViewModel | **Discard.** QuantumSlate's are better and already wired |
| `VirtualMascotView` | **Discard.** Quantum Boy is further along |
| Firebase, AppCheck, `google-services` | **Discard.** Unused weight |

### The frozen-sky problem

CosmicDaily's astrology is not computed. `getAstrologicalPlanets()`, `getMoonData()`,
`getAstrologicalAspects()`, `getCosmicResonance()` and all twelve `getAllHoroscopes()`
entries are hardcoded literals captured on the day the code was generated — Sun at Virgo
4.25°, "Waxing Gibbous, 78% illuminated". Ported unchanged, the mode would display late
August 2026's sky forever.

The *derived* functions are genuine: `getZodiacSignFromLongitude`, `getZodiacSignFromDate`,
`calculateAngularSeparation`, `detectAspect`, `calculateAllActiveAspects`,
`calculateSignCompatibility`, `calculateAstrologicalBalance`, `calculateJulianDay`.

**The functions are sound; the inputs are missing.** Supplying them (Phase I) is the largest
single item in this merge, and it has nothing to do with AI.

---

## 1. Architecture finding — the data layer is already single-source

An audit of QuantumSlate before planning any refactor:

- One `DashboardViewModel` (587 LOC), scoped to the dashboard back-stack entry.
- One `DashboardUiState` carrying weather, news, flights, Spotify, calendar and mascot, plus
  per-source `isLoading` / `error` / `lastUpdated` triplets.
- Nine repositories injected once via Hilt, `@Singleton`.
- Every dashboard is a pure consumer of the same `uiState`.

**There is no duplicated fetching, caching or polling anywhere in the app.** One API
connection per source already feeds every mode simultaneously. The single-source goal is not
a refactor to be undertaken — it is the existing architecture.

### Where the multiplication actually came from

The cost that caused Minimalist and Data-Dense to be retired on 2026-08-28 was **entirely
presentational**. Both surviving dashboards re-implement widget rendering inline:

- `QuantumEffectDashboard.kt:183–228` hand-rolls the calendar permission-missing branch, the
  empty branch, and `.take(3)`.
- `RetroNewspaperDashboard.kt:272–294` hand-rolls the same three branches again, differently.
- Both bypass `EnhancedWidgets.kt` (725 LOC) and `Phase2Widgets.kt` (478 LOC), which exist
  precisely to hold shared widget composables.

So every new mode re-derived empty states, error states, loading states and truncation rules
from scratch, and they drifted. Four modes meant four chances to get the calendar's
permission branch subtly wrong.

**Conclusion: the retired modes were not too generic — they were too manual.** The fix is a
presentation contract, not a data one. With one in place, a mode becomes a token set plus a
vocabulary table, and the marginal cost of the fourth mode approaches the cost of the first.

---

## 2. The three-layer contract

```
DashboardUiState       canonical data — one fetch, one cache, one truth     [EXISTS]
       ↓
WidgetPresenter        mode-specific vocabulary, framing, ordering          [NEW]
       ↓
Widget composable      one per widget type, takes presented model + style
                       tokens; never re-implements state branches           [PARTLY EXISTS]
```

The middle layer is the whole idea. A `WidgetPresenter` is a pure function —
`(DashboardUiState, ModeVocabulary) -> WidgetViewModel` — with no I/O, trivially unit
testable, and it is where "flight becomes launch mission" happens.

Adding a mode then means:

1. a colour/type token set in `ui/theme/`,
2. a `ModeVocabulary` table (strings, icons, orderings),
3. one layout composable arranging existing widgets.

It does **not** mean rewriting seven widgets.

This also consolidates a live duplication: `DashboardWidget` (in `WidgetPreferences.kt`) and
`WidgetType` (in `DashboardViewModel.kt:579`) are two parallel enums over the same seven
widgets. The lens layer should collapse them to one.

---

## 3. Connection audit — how much new network does Cosmic need?

The striking result of theming rather than rebuilding:

| Cosmic surface | Data source | New connection? |
|---|---|---|
| Zodiac wheel, planetary positions | Computed locally (Phase I) | **None** |
| Moon phase, illumination, next new/full | Computed locally (Phase I) | **None** |
| Aspects, compatibility, balance | Computed from the above | **None** |
| Observing conditions (cloud cover, seeing) | **Existing** OpenWeatherMap call — add `clouds` and `sys.sunrise/sunset` to `WeatherResponse` | **None** — 2 DTO fields |
| Sunrise / sunset / solar | Same response, or computed locally | **None** |
| Space dispatches | **Existing** RSS engine, pointed at a space feed | **None** — a URL |
| Launch missions | **Existing** aviationstack flights, cosmic vocabulary | **None** |
| Cosmic audio | **Existing** Spotify | **None** |
| Terrestrial transits | **Existing** `CalendarContract` | **None** |
| Horoscope prose, oracle | Insight provider chain (Phases L–N) | Optional, degradable |
| Space imagery | NASA APOD | **One** — free tier, droppable for v1 |

**One new network dependency for the entire mode, and it is optional.** Everything else is a
new presentation of bytes the app already fetches. This is the strongest argument for the
lens approach: the cosmic mode is nearly free at the data layer.

---

## 4. The cosmic lens

`ModeVocabulary` for `UiMode.COSMIC`:

| Widget | Default framing | Cosmic framing |
|---|---|---|
| Time & Date | Clock, day of week | Local time + **Julian Day**, sidereal time |
| Weather | Temp, condition, high/low | **Observing conditions** — cloud cover, seeing quality, humidity, moon interference |
| Calendar | Next 3 events | **Terrestrial transits** — same events, ephemeris framing |
| News | Headlines | **Dispatches** — same RSS engine; space feeds suggested, not forced |
| Flights | Flight, gate, status | **Missions** — "launch window" for departure, "landing" for arrival, live status unchanged |
| Spotify | Now playing | **Cosmic audio** — same track, same controls |
| Mascot | Quantum Boy, 5 moods | Quantum Boy, mood additionally weighted by sky conditions |

### The honesty constraint

The lens re-frames **vocabulary and visuals only**. It must never restate what the data says.

CosmicDaily could call a flight a Falcon 9 launch because its flights were invented. With
real aviationstack data behind it, a delayed BA117 is a delayed BA117 — the cosmic mode may
render it as a mission with a launch window and a countdown, but the carrier, number, times
and status stay literally true. Same for weather: deriving "poor seeing" from real cloud
cover is legitimate; inventing an observatory location is not.

**A lens that changes the noun is styling. A lens that changes the fact is a bug.**

---

## 5. Phases

### Phase I — Ephemeris core

Pure Kotlin. No UI, no AI, no network. New package `data/astro/`.

| # | Task |
|---|---|
| I1 | `MoonCalculator` — phase, illumination, age, next new/full, rise/set. Meeus ch. 47–49 |
| I2 | `PlanetaryCalculator` — geocentric ecliptic longitudes, Sun→Pluto. Truncated VSOP87 |
| I3 | Port the 8 genuine pure functions, repackaged, unchanged |
| I4 | `EphemerisRepository` — computes on demand, caches the day's snapshot (`AppDatabase` v3 → v4) |
| I5 | Port 5 real test cases; delete the 8 tautological ones; add almanac fixtures |

**Tolerance is fixed now at ±0.5° of ecliptic longitude.** That is far tighter than sign
placement requires. Chasing arc-seconds is the scope trap in this phase.

**Acceptance:** moon illumination within 1% of a published almanac across 10 dates spanning a
year; every planet's sign placement correct for the same dates. No network, no keys.

*No dependencies. Can start immediately.*

---

### Phase J — Presentation lens

The enabler. Do this **before** Cosmic, so Cosmic is its first customer rather than a fourth
hand-rolled dashboard.

| # | Task |
|---|---|
| J1 | Collapse `DashboardWidget` and `WidgetType` into one enum |
| J2 | Define `ModeVocabulary` + `WidgetPresenter` pure functions |
| J3 | One canonical composable per widget type, taking presented model + style tokens; all state branches (loading / error / empty / permission-missing / stale) live here **once** |
| J4 | Re-point `RetroNewspaperDashboard` and `QuantumEffectDashboard` at them; delete the inline re-implementations |
| J5 | Unit-test the presenters — no Compose needed |

**Acceptance:** both shipping modes render identically to today, with zero inline widget state
logic remaining in either dashboard file. Net LOC should fall.

**This phase pays for itself even if Cosmic is never built** — it closes the drift between the
two existing modes' permission and empty-state handling.

---

### Phase K — Cosmic mode

| # | Task |
|---|---|
| K1 | `UiMode.COSMIC("Cosmic", isShipping = true)` — `DASHBOARD_MODES`, `ModeIndicator` and swipe all derive from `UiMode.shipping` and update themselves |
| K2 | One branch in the `when` at `DashboardPager.kt:107` |
| K3 | Port the four visual components, repackaged `com.example.*` → `com.quantumslate.dashboard.cosmic.*` |
| K4 | Cosmic token set in `ui/theme/`; cosmic `ModeVocabulary` table |
| K5 | Add `clouds` + `sys.sunrise/sunset` to `WeatherResponse`; derive observing conditions |
| K6 | `CosmicDashboard` layout composable |

**Acceptance:** swipe to a third mode showing today's real, locally-computed sky alongside
real weather/flights/calendar under cosmic framing. **No AI in the build yet.**

---

### Phase L — Insight abstraction, deterministic tier first

Building tier 3 before any AI exists is deliberate: build cloud first and the offline tier
degrades into an "AI unavailable" toast. Build it first and the AI tiers become pure
enhancement.

```kotlin
interface InsightProvider {
    val tier: InsightTier                      // CLOUD, LOCAL, DETERMINISTIC
    suspend fun horoscope(sign: ZodiacSign, sky: SkySnapshot): InsightResult
    suspend fun oracle(question: String, sky: SkySnapshot): InsightResult
    suspend fun describeImage(image: SpaceImage): InsightResult
}

sealed interface InsightResult {
    data class Success(val text: String, val tier: InsightTier) : InsightResult
    data class Unavailable(val reason: Reason) : InsightResult
}
```

`Unavailable` is the load-bearing part. CosmicDaily's `askCosmicOracle` catches every
exception and returns the error message *as oracle prose* — `"Cosmic Telemetry notice: …"` is
delivered to the UI as a successful answer. A chain built on that can never detect failure, so
tier 2 would never run. **Typed results are the precondition for the whole fallback design.**

`TemplateInsightProvider` (tier 3) must be genuinely good:

| Surface | Deterministic implementation |
|---|---|
| Horoscope prose | Slot-filling grammar over *computed* inputs — ruling planet's current sign, active aspects to it, moon phase, element, modality. How horoscopes were written before LLMs, and more faithful to the real sky than a hallucinating model |
| Love / career / wellness scores | Derived from aspect harmony to the sign's ruler; seeded on `(date, sign)` so they are reproducible and do not reshuffle on refresh |
| Oracle | Reframed as a **reference panel** — tap a planet for position, dignity, active aspects, interpretations from a static corpus. Relabel the entry point; do not leave "Ask AI" pointing at something that cannot |
| Image text | NASA's own `explanation` field, already present on `SpaceImage` |

**Acceptance:** every cosmic feature works end to end in airplane mode with no keys
configured. The requirement is satisfied here, before any AI is written.

---

### Phase M — Tier 1, cloud

| # | Task |
|---|---|
| M1 | `GeminiInsightProvider` returning typed results |
| M2 | **Key moves to `EncryptedSharedPreferences`.** CosmicDaily's secrets-plugin setup bakes `GEMINI_API_KEY` into `BuildConfig` and ships it inside the APK; QuantumSlate's rule is that the app ships with no keys |
| M3 | `ChainedInsightProvider` walking CLOUD → LOCAL → DETERMINISTIC |
| M4 | Cache successes in Room with timestamps; a cold offline start shows the last real reading, labelled stale per Bible §6 |
| M5 | Provider badge in the UI — Cloud / Local / Offline |

Fall through on: blank key (skip instantly, do not burn a timeout), network error, HTTP
4xx/5xx, empty `candidates`, safety block.

**Cut the timeouts from 60s to ~10s.** With a working fallback beneath it, a minute of spinner
before tier 2 is worse than having no fallback at all.

---

### Phase N — Tier 2, local LLM

Two implementations, one interface. **LAN endpoint first:**

| Option | Cost | Notes |
|---|---|---|
| OpenAI-compatible HTTP endpoint (Ollama / LM Studio / llama.cpp server) at a user-configured base URL | ~2 days | Zero APK growth, no model download, no GPU/NNAPI matrix. For a tablet dashboard on a desk near a PC, the natural fit |
| On-device via MediaPipe LLM Inference (Gemma 3 1B, `.task`) | Substantial | Only if the tablet must be standalone. 0.5–2GB download, real latency on tablet silicon |

Scope the cleartext exception to the LAN host only, exactly as aviationstack is scoped today.

---

### Phase O — Settings, docs, device pass

AI provider preference (Auto / Cloud only / Local only / Off); a hard **never call cloud**
privacy switch; local endpoint URL; Gemini key field. Update `README.md`, `SETUP_GUIDE.md` and
`TESTING.md` with a cosmic section, including a full pass in airplane mode with no keys.

---

## 6. Locked decisions

| Decision | Choice |
|---|---|
| Astronomy vs interpretation | **Computation is deterministic and always available; interpretation is AI-enhanced and degrades.** Positions, phases, aspects and scores never touch an LLM |
| Single-source data | **Already the architecture.** One repository per source feeds every mode. No mode may add a second connection to a source another mode already has |
| New network dependencies | **At most one** (NASA APOD), and it is optional for v1 |
| Lens honesty | Vocabulary and visuals may change; facts may not |
| Mode cost | A mode is a token set + a vocabulary table + a layout. If a mode needs a new widget composable, the lens layer is wrong |
| Tier order | The deterministic tier is built **first** |
| Keys | The app ships with none. `EncryptedSharedPreferences` only, never `BuildConfig` |
| Ephemeris tolerance | ±0.5° ecliptic longitude. Fixed |

---

## 7. Risk register

| Risk | Impact | Mitigation |
|---|---|---|
| Ephemeris accuracy scope creep | Phase I never ends | Tolerance fixed at ±0.5°; almanac fixtures define done |
| Phase J touches both shipping modes | Regression in the only tested surface | Do it before Cosmic, while there are two modes to check rather than three; presenters are unit-tested without Compose |
| Adding a third mode re-incurs the cost the 2026-08-28 retirement removed | The reason Minimalist/Data-Dense died | Phase J is the answer, and is why it precedes Phase K |
| Cosmic lens drifts into misrepresenting real data | User misreads a real flight delay | Honesty constraint in §4; presenter unit tests assert facts pass through unaltered |
| Local LLM latency on tablet-class silicon | Tier 2 unusable | LAN endpoint first; on-device is a later, separate implementation |
| Room migration v3 → v4 | Data loss | All affected tables are API caches; destructive migration is already this project's precedent |

---

## 8. Sequencing

Phases I and J are independent and can run in parallel — I is pure astronomy, J is pure
presentation, and they do not share a file. K depends on both. L depends on I. M and N depend
on L. O is last.

The long poles are I (ephemeris + validation) and N (only if on-device is chosen).

---

## 9. Delivered — 2026-08-31

Implemented in one session, against the plan above. Every phase gate was compile + lint +
`testDebugUnitTest` before moving on, per the project's standing rule.

| Phase | State | Notes |
|---|---|---|
| I — Ephemeris | ✅ Complete | 7 new files in `data/astro`, 32 validation tests |
| J — Presentation lens | ⚠️ J1–J3, J5 complete; **J4 deferred** | See below |
| K — Cosmic mode | ✅ Complete | Third shipping mode, built on the lens |
| L — Insight abstraction + deterministic tier | ✅ Complete | Built before either model tier, as planned |
| M — Cloud tier | ✅ Complete | Typed results, 10s timeouts, key in `EncryptedSharedPreferences` |
| N — Local tier | ✅ Complete (brought forward) | OpenAI-compatible LAN endpoint |
| O — Settings, docs, device pass | ⚠️ Settings done; docs and device pass outstanding | |

Unit tests: **61 → 123**, 0 failures.

### Deferred: J4

Re-pointing `RetroNewspaperDashboard` and `QuantumEffectDashboard` at the lens was **not**
done. Both still carry their inline widget branches.

The reason is verification, not effort. Those two files are the only surface that has been
run on a physical device, and J4's own acceptance criterion is "renders identically to today"
— a claim that cannot be made from a build machine. The lens is proven instead by Phase K,
which is built entirely on it and adds no state branches of its own.

J4 remains worth doing, and is now a low-risk mechanical change with a tested target to move
to. It should be done with a device to hand.

### Deviations from the plan, and why

**I4 — ephemeris caching.** Specified a Room-cached daily snapshot at schema v4. Implemented
as in-memory memoisation instead: a full snapshot is about forty trigonometric evaluations,
which is cheaper to recompute than to read back across a database round-trip. Persisting it
would have meant carrying a migration forever to cache something cheaper than the cache.

**Schema v3 → v4 happened anyway**, for a different reason: `WeatherEntity` gained
`cloudCoverPercent`, `sunrise` and `sunset` (task K5). Destructive migration, consistent with
existing precedent — every table is an API cache.

**M4 — insight caching.** Specified Room persistence so a cold offline start would show the
last real reading. Implemented in memory, keyed by sign and day. The requirement was written
when "offline" meant "no reading at all"; with the deterministic tier always available, a cold
start with no network already produces a genuine reading of the current sky, so persisting
yesterday's cloud prose across process death buys very little for a schema migration.

**`InsightProvider.describeImage` omitted.** The plan's interface included it, but the NASA
APOD widget was marked optional for v1 and was not built. An interface method with no caller
and no implementation worth writing is dead API.

**Phase N brought forward.** The local tier was planned after M. The user's requirement was
specifically a *two-step* fallback, and a chain with a gap in the middle would not have
demonstrated it, so `LocalLlmInsightProvider` landed alongside the cloud tier.

### Fixed in passing

`WeatherRepository.toDomainModel()` dropped `humidity` and `windSpeed` when reading from the
cache — both were being stored and neither was being read back, so every cached render showed
zero for both. Found while adding cloud cover to the same mapping.

### What a device test needs to check first

1. The third mode appears in the swipe order and the mode indicator shows three dots.
2. The zodiac wheel renders at a sensible size, and the glyphs are not clipped.
3. The moon terminator looks like the real Moon tonight — this is the one piece of drawing
   whose correctness is easiest to eyeball and hardest to unit-test.
4. Airplane mode, no keys: every cosmic feature still produces a reading, and the badge says
   `OFFLINE`.
5. The two pre-existing modes are unchanged.

---

*Phases I–N implemented. Exercised on an emulator; one report from physical hardware is still
open.*
