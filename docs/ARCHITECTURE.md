# ARCHITECTURE

How QuantumSlate is put together, and the rules that keep it that way. For *where a
given declaration lives*, use [CODEMAP.md](CODEMAP.md) — it is generated from the
source and is the cheapest thing to read.

Verified against the tree on 2026-12-06.

---

## Shape

Single Gradle module (`:app`), Kotlin, Jetpack Compose, MVVM, Hilt, Room.
`minSdk 24`, `compileSdk`/`targetSdk 34`, JVM target 17. AGP 8.2.0, Kotlin 1.9.20,
Gradle 8.2 — **Gradle 8.2 and AGP 8.2 do not support JDKs newer than 17.**

```
MainActivity
  └─ QuantumSlateNavHost
       ├─ DashboardPager          swipe between shipping modes
       │    └─ <Mode>Dashboard    one file per mode, each declaring 3 pages
       │         └─ PagedDashboard
       │              └─ PageSection → widget composable
       │                   └─ ui/lens  decides how that widget looks in this mode
       └─ SettingsScreen           grouped by source
```

Data flows one way: `data/remote` (DTOs) → `data/repository` (joins Room cache +
network) → `domain/model` → view model → composable. **DTOs never leave `data/`.**

## The three shipping modes

`PreferencesManager.UiMode` is the single source of truth. `UiMode.shipping` is what
the pager renders, in enum order:

| Mode | `displayName` | Pages |
|---|---|---|
| `QUANTUM_DAILY` | Quantum Daily | Front Page · Weather & Almanac · Reading Room |
| `QUANTUM_EFFECT` | QuantumEffect | Overview · Operations · Comms & Audio |
| `COSMIC` | Cosmic | Sky · Readings & Day · Dispatches & Audio |

`MINIMALIST` and `DATA_DENSE` were retired on 2026-08-27 and **deleted on 2026-12-06** —
dashboards, typographies, palettes and enum values. A stored preference naming one resolves
to `UiMode.default`, because `enumOrDefault` matches by name and falls back; nothing calls
`valueOf`. `isShipping` stays, since `UiMode.shipping` filters on it and a future mode may
be built behind it before it is navigable.

## The widget lens

The thing most worth understanding. Early on, every widget had a hand-written variant
per mode, so N widgets × M modes was the cost of any change. `ui/lens` inverts that:
a widget renders its data once, and `WidgetPresenter` + `ModeVocabulary` supply the
frame, the wording and the type treatment for the current mode.

**So: add a widget once, in `ui/components`, and present it through the lens.** A new
`if (mode == ...)` branch inside a widget is the smell this layer exists to remove.

All three themes went through the lens on 2026-12-06 (MERGE_PLAN phase J4). Before that,
only Cosmic did: Quantum Daily and QuantumEffect used `WidgetPresenter` for now-playing
alone and hand-wrote the rest, so weather, calendar, news and flights each carried their own
reading of `uiState` — and each got it differently. The newspaper's weather printed
`weatherError ?: "Forecast unavailable"` for a null reading, which announced "unavailable"
while a fetch was still in flight and said nothing at all when the real problem was location
access being off. Those four widgets across two modes were the duplication; it is gone.

Two pieces of the lens exist because of that work:

- `WidgetFrame` takes a `header` slot. The newspaper sets its headings in a serif inside a
  ruled box and QuantumEffect draws them on a scanlined panel, so neither wants the default
  title row; passing an empty lambda suppresses it and the mode's own container supplies it.
- `WeatherView` carries `sunrise`, `sunset` and `cloudCoverPercent` directly. They were
  reachable only through `observing`, which only the cosmic lens populates — so a
  conventional mode needing sunset had to bypass the lens and read `uiState.weather`.

On 2026-12-06 the previous generation of widgets was deleted: `EnhancedWidgets.kt` and
`Phase2Widgets.kt`, 1,203 lines with no call sites, which J4 had left compiling beside their
replacements.

`WidgetFrame` also owns the **motion** between states, and the rule there is what it does not
animate. `contentKey` collapses every `Content` to one key, so data arriving updates a panel in
place and only a change of state crossfades — keying on the presentation itself would fade the
weather panel on every reading, which is the precedence rules' problem arriving by another
route. `stateKey` is public so that this is a tested property rather than a comment.

## Stability, and why it is an architecture question

Compose infers `List<T>` as unstable whatever T is, so a composable taking a parameter that
holds a list can never be skipped. Every widget takes `DashboardUiState`, so before 2026-12-06
a weather refresh recomposed every panel in the current mode. Five `@Immutable` annotations
took skippable composables from 279/517 to 313/518. Measure, never guess:

```powershell
./gradlew assembleDebug -PcomposeMetrics=true     # -> app/build/compose-reports
```

`@Immutable` is a promise. The one on `DashboardUiState` carries the reasoning; read it before
breaking it.

**The remaining 32 non-skippable composables are a layering problem, not a missing annotation.**
They take `List<NewsArticleEntity>`, `List<CalendarEventEntity>`, `SkySnapshot` and
`List<PlanetaryPosition>` directly — the cosmic widgets and the calendar timeline reaching
around the lens for their data. `EventView`, `HeadlineView` and `FlightView` are stable because
they *came* from the lens. So Room entities are in the UI, which the DTO rule below says they
must not be, and the fix is to give those widgets lens view types rather than to annotate
`data/` into looking immutable.

## Where data comes from

| Area | Source | Key needed |
|---|---|---|
| Weather, air quality | Open-Meteo | No |
| Calendar | `CalendarContract` on the device | No (runtime permission) |
| News | User's RSS/Atom feeds | No |
| Now Playing | `NotificationListenerService` on active media sessions | No (listener access) |
| Sky (sun, moon, planets, aspects) | Computed on device in `data/astro` | No |
| Device vitals, next alarm | Android APIs | No |
| Photos | Device photo library | No (runtime permission) |
| Flights | AeroDataBox, or aviationstack | Yes |
| Written text (Morning Edition, Galactic Wire) | Template → local model → Gemini | Only beyond template |
| Wire picture | Pixel collage → ComfyUI → Gemini | Only beyond collage |

Keys live in `EncryptedSharedPreferences` via `PreferencesManager` and are redacted
from network logs. **Never log a key, never put one in a default, never commit one.**

## Chains, not switches

Written text and pictures each go through a provider chain that degrades instead of
failing: `data/insight/ChainedInsightProvider` and
`data/illustration/WireIllustrationRepository`. Every tier reports *why* it was
skipped, and Settings shows that per source (`ui/screens/settings/SourceStatus.kt`).

The rule this encodes: **a missing key or an unreachable service must downgrade the
output, never blank the widget.** Every widget renders from the Room cache and shows
how stale it is.

Both chains end in a tier that cannot fail, so neither ever returns "unavailable" and no
caller has a failure case to render. Three structural facts make that true, and
`OfflineGuaranteeTest` pins each, because losing one is silent — nothing crashes, a panel
just goes empty:

1. The terminal tier is **last in enum order**. Both chains sort providers by tier ordinal,
   so declaration order *is* the fallback order.
2. **No policy can filter the terminal tier out.** `InsightPolicy.allows` returns true for
   `DETERMINISTIC` under every policy, "No AI" included.
3. If it ever were missing, both chains call `error()` rather than return prose no provider
   produced. A deliberate choice, so it is pinned too.

Both chains ask the same question of the same code: `IllustrationTier.policyEquivalent` names
the writing tier each picture tier answers to, and `IllustrationChain` calls
`InsightPolicy.allows` through it. Until 2026-12-06 it had its own `when` and the rule existed
twice. The two enums stay separate because the vocabularies genuinely differ — a picture's last
resort is a pixel collage, a reading's is a template — and it is the policy question that is
shared, not the tiers.

## Offline and local endpoints

A local model or a ComfyUI on the LAN is plain HTTP. `data/remote/LocalCleartextGuard`
permits cleartext only for private address ranges; everything else stays HTTPS. If you
touch network config, that guard and `res/xml/network_security_config.xml` move
together.

## Background work

`work/` holds the WorkManager pieces. `QuantumSlateApplication` implements
`Configuration.Provider` and supplies a `HiltWorkerFactory` — WorkManager's default
startup initializer is **removed** in the manifest, not merged, because a custom
factory needs to win. Periodic work goes through `enqueueUniquePeriodicWork`.

## Testing

| Suite | Count | Needs |
|---|---|---|
| `app/src/test` | 235 `@Test` across 21 files | JVM only |
| `app/src/androidTest` | 23 `@Test` across 4 files + runner | Device or emulator |

**4 of the instrumented tests have never been executed** — `OfflineDashboardTest` was written
and compiled on a machine with no device attached. Its first run is part of a device pass.

Those counts are generated into [CODEMAP.md](CODEMAP.md) — read them from there
rather than quoting this table, which can age.

The instrumented runner resets the start theme, because a leftover preference from a
manual walk-through once failed four tests.

## Conventions worth keeping

- One Hilt module per concern in `di/`. Every binding lives there, nowhere else.
- Room migrations are destructive on purpose: every table is an API cache.
- `data/astro` is pure. No I/O, no Android types — that is why it is cheaply testable.
  Its ground truth is definitional instants, eclipses, geometric invariants and, since
  2026-12-06, published US Naval Observatory rise and set times recorded as fixtures. Never
  the implementation's own output.
- **A mode's wording lives in `ModeVocabulary`**, never in a widget body. It carries labels
  and limits only — a mode may rename a flight, not restate it, and a test pins that by
  comparing the same flight across all three vocabularies.
- Retired code stays in the tree only while it still compiles for free. When it costs
  a fix, delete it instead — as the two retired modes were, and as the pre-lens widgets were
  once a dead parameter in one of them became the build's only warning.
- **Nothing ticks while nothing is on screen.** A stopped Activity keeps its composition, so a
  `LaunchedEffect` with a `delay` keeps running on a docked tablet that nobody is looking at.
  Display tickers go through `rememberNow`, which pauses below `STARTED` and waits to the next
  boundary rather than a fixed period; loops that reach a repository wrap `repeatOnLifecycle`
  themselves. The screen saver is its own `LifecycleOwner` and RESUMED while dreaming, so this
  does not freeze it.
- **Every clickable gets a role**, and one that opens something gets an `onClickLabel`. Page and
  mode dots are `Role.Tab`; a row that flips a boolean is `Role.Switch`, since announcing it as
  a button loses the state. A null `contentDescription` is for something a neighbouring label
  already describes — check the parent's `semantics` before "fixing" one.
