# QuantumSlate Android Dashboard - Progress Log

> Reverse-chronological: newest first. This is the record of what was **done and
> verified**, with dates. It is long on purpose — read the top section for current state
> and search for a date or a feature name rather than reading it through. For how the app
> works now, [ARCHITECTURE.md](ARCHITECTURE.md); for where code lives,
> [CODEMAP.md](CODEMAP.md).

## Current Status: 🟡 POLISH PASS DONE — awaiting one device pass for all of it

**Last verified:** 2026-12-06 — 235/235 unit, lint 0 errors, 0 Kotlin warnings, `assembleDebug` ✅,
`assembleDebugAndroidTest` compiles. Two things need a device, and they are the same sitting:
the lens refactor has not been seen on a tablet (the non-content widget states changed
appearance by design — `../TESTING.md` step 17), and `OfflineDashboardTest` has never been
executed (step 18). The other 19 instrumented tests last passed 2026-09-14 (Pixel_10a,
API 37) and have not been re-run since.

APK: `app/build/outputs/apk/debug/app-debug.apk`

**Device test (user, 2026-09-14):** everything in Round 2 works on the tablet. The ComfyUI
picture tier has not been tried from the tablet yet.

Plan of record for this work: [MERGE_PLAN.md](archive/MERGE_PLAN.md), phases I–O.

---

## The December polish pass (2026-12-06)

Six pieces, in the order they were done, each its own commit. The theme that emerged partway
through was not the one planned: almost everything worth fixing was something that had been
*measured wrong or not measured at all*, rather than something badly designed.

### What J4 left behind

`ui/components` still held the pre-lens generation of widgets. `EnhancedWidgets.kt` and
`Phase2Widgets.kt` — 1,203 lines — had zero references outside their own files across all of
`app/src`, with no `@Preview` in either. J4 put the dashboards on the lens and left the old
widgets compiling quietly beside the new ones.

Two names were declared **twice in the same package**, which is what made this hard to see:
`StaleDataIndicator` in both EnhancedWidgets and ErrorWidgets, and `MascotWidget` in both
Phase2Widgets and MascotWidget.kt. Both pairs compiled only because the signatures differed —
`MascotWidget` by `size: Float` against `size: Int`, the kind of overload pair that silently
resolves to the wrong one the first time someone omits the argument.

The rule that fired was CLAUDE.md's own: retired code stays only while it compiles for free,
and the single Kotlin warning in the build was an unused parameter inside a dead widget. That
dead signature also took a `SpotifyTrackEntity` straight into a composable — a `data/` type in
a UI parameter list, which is the boundary the lens exists to hold.

`StaleDataIndicator(lastUpdated, cacheLevel)` was the one live declaration and moved to
ErrorWidgets.kt beside the other overload. Keeping both in one file is deliberate: it puts the
duplication somewhere it cannot be missed. They differ in appearance as well as signature, so
converging them changes what two widgets look like.

### 50 dead resources, and two that were not dead

Lint reported 52 unused. Each was checked for `R.<type>.<name>` in Kotlin and
`@<type>/<name>` in `res/` and the manifest before anything was deleted, because lint is wrong
about resources reached dynamically or from XML metadata.

Fifty were genuinely unreferenced: 40 strings, 7 drawables, 3 font-family wrappers (the family
XMLs only — `Typography.kt` references the `.ttf` files directly and all eleven survive). The
strings included `minimalist_mode`, `data_dense_mode` and `retro_mode` from the mode deletion,
and a set of `cache_*` and `error_*` labels from before wording moved into `ModeVocabulary` —
which is where a mode's words live here, so `strings.xml` is vestigial by design rather than
under-used.

Two were never connected rather than dead, and that was the more interesting half.
`widget_description_time_weather` existed because someone meant the home-screen widget to
describe itself in the picker, and the `appwidget-provider` had no `android:description` at
all. `widget_refresh` existed because someone meant the refresh button to have a real label,
and the layout hardcoded `"Refresh"`. Both are now wired up.

Three placeholder values in that layout moved from `android:text` to `tools:text`. They are
overwritten on every widget update, so as `android:text` they were shipped strings a screen
reader would announce before the first bind — a widget reading "12:00, Mon, Jan 1" whatever the
time. And the refresh button grew from 24dp to 40dp with 8dp of padding, so the icon looks
identical and the touch target stops being a third of the recommended minimum.

**Lint: 113 warnings → 25.**

### Nothing ticks while nobody is looking

A dashboard is left running rather than opened and closed, so "while composed" and "while on
screen" are not the same thing here: an Activity that is stopped keeps its composition, and on
a permanently docked tablet stopped is the normal state. Six loops were running in it.

Two cost money. `rememberEdition` asked `EditionRepository` for the Morning Edition every five
minutes and `QeGalacticWire` asked for the galaxy edition every thirty, each from inside a
`LaunchedEffect`, and behind those sit the insight and illustration chains — a local model, or
Gemini. Both now pause below `STARTED`. The re-fetch on resume is not an extra call: `force` is
false by then and both repositories answer from the day's cache.

Three were waste rather than spend: a 30-second battery re-read, a 30-second clock for the next
alarm, and `TimeDateViewModel`'s one-second clock. That last was the worst, because it did not
even need a composition — a `while (true) { delay(1000) }` in `init` writing to a
MutableStateFlow, ticking 86,400 times a day for the life of the ViewModel whether or not any
screen collected it. Now `stateIn(WhileSubscribed(5_000))`, which stops when the last collector
goes away.

The sixth, `rememberNow`, was the shared display ticker and is now its own file. Besides
pausing, it waits to the next boundary rather than a fixed period, which fixed something nobody
had noticed: `delay(1000)` from an arbitrary start means the displayed second changes at an
arbitrary offset into each real second, so the clock could still read 10:59 a moment after
11:00 had arrived. `Ticker.millisUntilNextTick` is pure and tested on the property that
matters — from any instant, adding the wait lands on a boundary — over seven periods and 2,000
offsets each, which a fixed-period delay satisfies only at the one instant it starts aligned.

Two more turned up later in the mascot: its dance frames and pose stages, same cause.

Nine `collectAsState` became `collectAsStateWithLifecycle`. **Worth being precise:** no
StateFlow here used `stateIn`/`WhileSubscribed` upstream and the periodic data refresh lives in
WorkManager, so that change saves recomposition, not network. The network saving is the two
repository loops. The original plan said otherwise and was wrong about the mechanism.

Safe inside the screen saver, which is where a frozen clock would be worst: the dream is its
own `LifecycleOwner`, sets `setViewTreeLifecycleOwner`, and moves itself to RESUMED in
`onDreamingStarted`. Checked before the change, not after.

### The recomposition finding

The 29-field `DashboardUiState` was worth looking at, but the field count was not the problem.
Every widget composable takes the whole `uiState`, Compose infers `List<T>` as unstable whatever
T is, so `DashboardUiState` was unstable, so **no composable taking it could ever be skipped**.
A weather refresh recomposed the headlines, the flights, the calendar and the mascot.

Compose's own stability report says so, and there is now a switch to produce it:

```powershell
./gradlew assembleDebug -PcomposeMetrics=true     # -> app/build/compose-reports
```

| | before | after |
|---|---|---|
| skippable composables | 279 / 517 | **313 / 518** |
| unstable arguments | 123 | **82** |

Five `@Immutable` annotations did it: `DashboardUiState`, `WidgetLayout`, `WeatherView`,
`NowPlayingView`, and `SettingsUiState` — which was worth 11 non-skippable composables alone.
These are promises, so the reasoning lives in a comment on `DashboardUiState`: every field is a
`val`, the view model only ever replaces the object with `copy()`, and the collections arrive as
fresh lists from Room and the `data/` mappers with no mutable handle retained. If that stops
being true the annotation must go, because Compose would show a stale panel and nothing would
report an error.

**What this does not do, and the finding underneath it.** The remaining 32 non-skippable
composables mostly take domain types and Room entities directly — `List<NewsArticleEntity>`,
`List<CalendarEventEntity>`, `SkySnapshot`, `List<PlanetaryPosition>`. No annotation fixes
those, because the unstable thing is `List` itself. They are the cosmic widgets and the calendar
timeline, which reach around the lens for their data instead of taking a view type from it.
`EventView`, `HeadlineView` and `FlightView` were already stable precisely because they came
from the lens. **So Room entities are in the UI, which CLAUDE.md says they must not be, and the
fix is to finish what J4 started rather than to annotate the data layer into looking immutable.**
That is the next real piece of architecture work here.

### Dead plumbing

- `getOverallFreshness` — no callers, and took a `CacheManager` it never used.
- **The entire dark-mode chain.** A `DarkMode` preference was read in the view model, carried in
  `DashboardUiState`, passed through `DashboardPager` into `RetroNewspaperDashboard` and on into
  `QuantumSlateTheme`, where `useDarkTheme` was computed from it and then never used — the
  colour scheme comes from `uiMode` alone. `saveDarkMode` had no caller anywhere, so there was
  no way to set it and no effect if you had. Not a broken setting: four layers of plumbing to a
  discarded value. Each mode has one designed palette, so `Theme` says that in a comment instead
  of pretending to offer a switch; night behaviour is `DisplayPolicy` and `NightFace`.
- The public `cacheStatus` StateFlow, which nothing outside the view model collected.

Non-deprecation Kotlin warnings: 4 → **0**.

### Motion and roles, written once

Before J4 this would have been twelve edits. One `AnimatedContent` in `WidgetFrame` now covers
every widget in every mode.

The decision that matters is what *not* to animate. `contentKey` collapses every `Content` to one
key, so arriving data updates the panel in place and only a real change of state crossfades.
Keying on the presentation itself would have faded the weather panel on every reading — the same
mistake the precedence rules exist to prevent, arriving by another route. That is a property, so
`stateKey` is public and three tests pin it; making the key carry the data fails exactly the
first of them.

A fade and nothing else, 220ms in and 140ms out, `SizeTransform(clip = false)`. No slide and no
scale: nothing should move across a wall display for someone who would rather it did not.

29 `clickable` modifiers had **no role at all**. All 18 real ones now do, and the ones that open
something carry an `onClickLabel`, so TalkBack says "double tap to read this article" rather
than "button". Page dots and mode dots are `Role.Tab` since they navigate; a settings row that
flips a boolean is `Role.Switch`, because announcing it as a button loses the state.

Two of seven null `contentDescription`s were wrong. One was the photo frame, where the photo is
the whole content and null announced nothing. The other was the mascot — and it was not wrong: I
changed it and put it back, because both callers already wrap the image in a Box that sets the
description from the mood, so describing the image too would have TalkBack say it twice. The
comment there now says so, to stop the next person fixing it the same wrong way.

### One policy rule, four settings files

`IllustrationChain` gated on policy with its own `when`, so the rule behind "No AI" existed
twice in two files — agreeing, but only because nobody had edited one. `IllustrationTier` now
names the writing tier each one answers to, so both chains call `InsightPolicy.allows`. The two
enums stay separate because the vocabularies genuinely differ: a picture's last resort is a
pixel collage, a reading's is a template. What was shared was never the tiers, only the
question. `OfflineGuaranteeTest` can no longer compare two rules, so its comment now says what
it does pin — the correspondence, end to end through the real chain.

`SettingsScreen.kt` was 1,330 lines doing four jobs, split along the section banners it already
had: `SettingsScreen.kt` (361, scaffolding and routing), `SettingsSourceCards.kt` (608),
`SettingsAppCards.kt` (331), `SettingsControls.kt` (335).

One mistake there worth recording: pruning the import blocks by searching each file's body for
each imported symbol drops `androidx.compose.runtime.getValue`, which nothing names because
`by` resolves to it, and mangles an aliased import — 30 compile errors. The second attempt gave
every file the full 90-line block, confirmed a clean build, and only then pruned to 28–46 each
with the compiler as the oracle rather than inspection.

### Verified, and not

235/235 unit tests (13 new), lint 0 errors, 0 Kotlin warnings, `assembleDebug` ✅, 127 source
files. Three mutation checks: a truncating modulo in the ticker, an animation key that carries
data, and `IllustrationTier.DEVICE` repointed at `CLOUD` — each failed exactly the test meant
to catch it.

**None of it has been on a tablet.** `../TESTING.md` step 19 is 34 rows across five groups, and
steps 17, 18 and 19 are one sitting by request — they overlap, and a failure in one will look
like a failure in another. The honest summary of this pass is that it is a verified build of a
great many small claims, several of which only a device can settle: whether the fade reads well
at arm's length, whether TalkBack says what the roles promise, whether the tickers resume as
well as pause, and whether the overnight battery drain actually fell.

---

## Phase E — the two astro gaps, closed (2026-12-06)

Both items had been carried in *Known gaps, recorded rather than fixed* since September. Both
are small; neither was a guess.

**`interpolateCrossing` is now total rather than safe-in-context.** The divisor
`firstAltitude - secondAltitude` genuinely cannot be zero where `riseAndSet` calls it — one
sample is below the horizon and the other is not, by the branch that selects the call. The
problem was never reachability; it was that the invariant lived at the call site while the
division lived in the function, and the failure if that ever drifted is silent and absurd
rather than loud: the quotient is `Infinity` or `NaN`, `NaN.toLong()` is `0`, and the tablet
prints a moonrise of 1 January 1970 with nothing having thrown. Equal or non-finite samples now
collapse to the earlier instant, and the fraction is clamped into the bracket, so the answer is
always a time between the two samples whatever the function is handed. It is `internal` instead
of private purely so a test can reach it; nothing else calls it.

Mutating it back to the bare division fails the new test with
`but was: -9223370248633975809` — which is the bug stated as a number.

Two `asin` calls in `altitude` were clamped to `[-1, 1]` in the same pass. Their arguments are
within range mathematically but can exceed it by an ulp when the Moon passes near the zenith,
and `asin(1.0000000000000002)` is `NaN` — which would make every comparison in `riseAndSet`
false and report *no moonrise at all* for that day. Same family of bug: a silent wrong answer,
not a crash.

**Moonrise and moonset now have a published anchor.** `EphemerisTest` previously had three
kinds of ground truth, none of them a measured time — definitional instants, eclipses, and
geometric invariants — plus a self-validating rise test that proves the interpolation finds the
crossing of the altitude series without proving the series. A lunar theory wrong by a degree
would have been interpolated faithfully.

Fixtures come from the US Naval Observatory's own API (`aa.usno.navy.mil/api/rstt/oneday`,
fetched 2026-12-06) and are recorded in the test so it needs no network. Three locations
because the failure modes differ: London for the northern mid-latitude case, New York for a
different longitude on the same hemisphere, and Sydney because a sign error in the observer's
latitude is invisible north of the equator.

Measured residuals, geocentric solver against USNO's topocentric one:

| | rise | set |
|---|---|---|
| London, 1 Sep 2026 | −4 s | +2 s |
| New York, 15 Jan 2026 | +33 s | −17 s |
| Sydney, 20 Mar 2026 | −22 s | −6 s |

Better than expected. `MoonCalculator.altitude` deliberately omits topocentric parallax, which
displaces the Moon by up to ~1° and could have cost minutes near the horizon; at these
latitudes it evidently does not, because the `RISE_SET_ALTITUDE = 0.125°` threshold from Meeus
15.1 already nets mean parallax against refraction. The tolerance is set at 90 seconds — about
2.7× the worst residual, not an aspiration. Perturbing the threshold to 0.60° fails it with
residuals of 127–232 seconds, so a regression in the lunar theory cannot hide inside it.

All six locations are measured before anything is asserted, so one failure message carries
every residual rather than only the first to break.

**Verified:** 227/227 unit tests, lint 0 errors, `assembleDebug` ✅. Nothing here touches the
UI or needs a device.

---

## Phase O — the offline pass (2026-12-06)

The second half of Phase O. The first half — README and SETUP_GUIDE covering the cosmic mode
and the insight tiers — landed with the docs consolidation earlier today.

### What was already covered, and what was not

`InsightChainTest` (16) and `IllustrationTest` (9) already cover how each chain walks its
tiers, each with its own fakes. What nothing covered was the **preconditions** of the
guarantee — the structural facts that make "the chain always terminates" true. A component
test cannot catch their loss, because each builds its own chain and never asks whether the
real one can still reach its last tier.

`OfflineGuaranteeTest`, 9 tests:

| Pins | Why it matters |
|---|---|
| No policy can switch off the terminal tier | A policy added later that forbade it would turn a graceful degrade into the chain's `error()`. This is the assertion that holds for a policy nobody has written yet. |
| The terminal tier is last in enum order | Both chains sort by tier ordinal, so reordering the enum silently puts a tier that *can* fail at the end. |
| The badges read "Offline", "Local", "Cloud", "On-device" | The tester reads these off the screen in `../TESTING.md`, and a user is entitled to know whether prose came from a cloud model or their tablet. |
| The two chains agree about every policy | `IllustrationChain` gates on policy with its own `when` rather than `InsightPolicy.allows`, so the rule is written twice. |
| With no keys, every entry point answers under every policy | horoscope, oracle and write × all four policies. |
| Airplane mode falls through as an unconfigured tier does | `NO_NETWORK` is a different reason from `NOT_CONFIGURED` and must be handled the same way. |
| Every skipped tier records why | "No key" and "your local server is asleep" need different fixes, and Settings builds its status line from these reasons. |
| A chain missing its terminal tier fails loudly | Returning prose no provider produced would be worse than crashing. Pinned because it is a choice. |

**Both of the subtle ones were mutation-checked.** Making `LOCAL_ONLY` also permit the cloud
picture tier failed exactly one test (`the two chains agree`); moving `DETERMINISTIC` out of
last place failed three. Each loop over an enum also asserts the set is non-empty, so none of
them can pass over nothing.

### Found on the way

`IllustrationChain` duplicates the policy rule instead of calling `InsightPolicy.allows`.
Left as it is — the tier vocabularies genuinely differ (`IllustrationTier.DEVICE` is
"On-device", `InsightTier.DETERMINISTIC` is "Offline") and a conversion would be its own
small abstraction. The equivalence test makes the drift loud, which was the actual risk.

### The instrumented half

`OfflineDashboardTest`, 4 tests: every shipping mode renders with nothing configured, the
newspaper masthead reads "set by offline press", Settings opens on a keyless install (where
the 2026-09-13 crash lived), and the shipping set is the size this suite claims to cover.

**It has never been executed.** No device is attached to this machine, so it was written and
**compiled** (`assembleDebugAndroidTest`; classes and the Hilt injector generated) but not
run. Its first run belongs to the device pass, and needing adjustment then is expected rather
than a regression. Same line as G2 in August: deferred rather than faked.

Its scope is narrower than the step it supports: clearing the keys makes the model tiers
report `NOT_CONFIGURED` and skip without touching the network, which is a fresh install. It
cannot toggle the radio, so airplane-mode-with-keys-saved — where providers report
`NO_NETWORK` after a real attempt, on a different timing path — stays manual.

### Device script

`../TESTING.md` step 18, split to match: **18a** nothing configured (8 rows, including timing
the edition, since a pause means a tier is being contacted without a key), **18b** keys saved
in airplane mode (8 rows, including that Settings keeps "no network" and "not configured"
distinguishable).

### Verification

225/225 unit tests, lint 0 errors / 113 warnings. `assembleDebugAndroidTest` compiles. The
4 instrumented tests are unrun.

---

## Phase J4 — all three themes on the widget lens (2026-12-06)

Deferred on 2026-08-31 because the acceptance criterion was "renders identically to today"
and the two files involved were the only device-verified surfaces in the app. Taken now
because Cosmic has since driven the full lens on real hardware, so the lens itself is no
longer the untested part.

### What was actually duplicated

`WidgetPresenter` exposes five presenters. Before this change:

| Dashboard | Presenters used |
|---|---|
| Cosmic | weather, calendar, news, flights, nowPlaying |
| Quantum Daily | nowPlaying only |
| QuantumEffect | nowPlaying only |

So weather, calendar, news and flights were hand-written twice more, and each copy decided
loading / empty / failed / permission-blocked for itself. They did not agree:

- The newspaper's weather printed `weatherError ?: "Forecast unavailable"` whenever the
  reading was null — so it said "unavailable" while a first fetch was still in flight, and
  said nothing at all when the real cause was location access being off. QuantumEffect had
  the same shape with "NO SIGNAL".
- Neither showed a staleness note. A failed refresh over good cached data looked identical
  to a successful one.
- The newspaper's flight panel rendered every tracked flight, ignoring `flightLimit`.
- Only the news widget in Quantum Daily distinguished loading from empty from failed, and it
  re-derived the precedence rules inline.

All four widgets in both modes now go through `WidgetPresenter` + `WidgetFrame`. Content
rendering is unchanged; the non-content states are the shared ones, which means they look
different from before and gained a retry affordance and the staleness line.

### Two additions the refactor required

1. **`WidgetFrame` takes a `header` slot.** The newspaper sets headings in a serif inside a
   ruled `PaperBox`; QuantumEffect draws them on a `QePanel` with corner ticks. Neither wants
   the default title row, and both already draw their own — so passing an empty lambda
   suppresses it. Cosmic is untouched: the default is the old behaviour.
2. **`WeatherView` carries `sunrise`, `sunset` and `cloudCoverPercent` directly.** They were
   reachable only through `observing`, which is populated for the cosmic lens alone. So the
   newspaper's almanac and QuantumEffect's cloud-cover bar had no way to get them *through*
   the lens and had to read `uiState.weather` — exactly the bypass the layer exists to
   remove. A test now pins that they arrive with `observing` null.

### ModeVocabulary.QuantumEffect

The HUD's wording — "NO VESSELS TRACKED", "NO INCOMING TRANSMISSIONS", "NO OBJECTIVES IN
RANGE" — was written inline in the panels, so the mode's voice was spread across widget
bodies and could not be changed in one place. It is now a vocabulary entry like `Cosmic`,
and a test fails if such a string reappears in a widget.

### Retired modes deleted

Minimalist and Data-Dense were retired on 2026-08-27 and kept "while they compile for free".
They were referenced by nothing, and their presence made every count of "how many modes"
wrong — the README claimed four until 2026-12-06. Deleted: both dashboards (450 lines),
`MinimalistTypography`, `DataDenseTypography`, the unused `val Typography` alias, their
palettes in `Color.kt`, their colour schemes and `when` branches in `Theme.kt`, and the
`MINIMALIST` / `DATA_DENSE` enum values.

Removing the enum values is safe because `enumOrDefault` matches a stored preference **by
name and falls back** when no entry matches; nothing calls `valueOf`, and `getDefaultUiMode`
already filtered on `isShipping`. A tablet whose prefs still say `MINIMALIST` opens on
Quantum Daily. `isShipping` is kept — `UiMode.shipping` filters on it, and a future mode may
be built behind it before it is navigable. `QuantumSlateTheme`'s default parameter pointed at
`UiMode.MINIMALIST` and now points at `UiMode.default`.

Net: **592 insertions, 966 deletions** across 15 files.

### Verification

| Check | Result |
|---|---|
| Unit tests | 216/216 (212 + 4 new lens tests) |
| Lint | 0 errors |
| `assembleDebug` | APK produced |
| On a device | **Not checked.** See below. |

**This is the part a device still has to settle.** The acceptance criterion is "renders
identically to today", and only the *content* states can be claimed: they render the same
fields through the same composables. The empty, loading, failed and permission-blocked states
deliberately look different now — they are `EmptyStateWidget` / `ErrorStateWidget` /
`WidgetLoadingIndicator` styled by each mode's Material theme, instead of a bespoke line of
text per widget. Both modes need a walk-through with: keys present, keys absent, calendar
permission denied, and airplane mode over warm cache.

---

## Round 2 · Phase M — Test pass & handoff (2026-09-14)

| Check | Result |
|---|---|
| Unit tests | ✅ 212/212 (+9 `IllustrationTest`: chain order and policy, checkpoint choice, workflow graph, scene brief, `LocalCleartextGuard` address ranges) |
| Instrumented | ✅ 19/19. The first run failed 4 tests because the walk-through had left "open in QuantumEffect" in the app's prefs; the test runner now also resets the start theme, so leftover data cannot break the suite again. |
| Lint | ✅ 0 errors (115 warnings, unchanged kinds) |
| Portrait walk-through | ✅ All 9 pages (3 themes × 3 pages) render, no crash in the crash buffer |
| Landscape walk-through | ✅ Same 9 pages at 2424×1080 / 280 dpi: two columns on every page, nothing clipped. Emulator rotation and density restored afterwards. |
| APK | ✅ `app/build/outputs/apk/debug/app-debug.apk` (25.7 MB) |

### To verify on the tablet (not possible on the emulator)

1. **AeroDataBox:** paste a key in Settings → Flights, then track a flight.
2. **Model-written text:** with a Gemini key or a local model, check that the Morning Edition and the Galactic Wire say "Gemini" or "local model" instead of "offline".
3. **ComfyUI from the tablet:** start ComfyUI on the PC with `--listen`, enter `http://<PC address>:8188` in Settings → Galactic Wire pictures, and press **Draw today's picture again**. The status line says which tier drew it and why others were skipped.
4. **Local model over plain HTTP:** this was broken before L4 (see below) and should now work.
5. **Screen saver and keep-screen-on** on real charging and docking.

---

## Round 2 · Phase L — Bigger bets (2026-09-14)

| # | Status | Notes |
|---|---|---|
| L1 Photo frame | ✅ | Settings → **Photo frame**: the system folder picker grants access to one folder (persisted; no storage permission; nothing leaves the device). Photos from the folder and one level of subfolders, shuffled, re-listed every 30 min; cross-fade with a slow pan/zoom; interval 15 s / 30 s / 1 min / 5 min. On each theme's third page ("From the Photo Desk" in newsprint grey, "Visual feed", "Observations"). **Photos as the screen saver** shows a full-screen slideshow with a small clock that moves corner to corner every minute. Verified: picker → allow → "4 photos" → frame in all three themes. |
| L2 AeroDataBox | ✅ (needs a key to verify live) | Settings → Flights → **Provider**: aviationstack (100/month) or AeroDataBox (400 units, status lookup is Tier 2 = 2 units → ~200/month; HTTPS; gates, terminals, revised times; personal use) via **API.Market** (`x-api-market-key`) or **RapidAPI** (`X-RapidAPI-Key` + host). Paths, headers and fields taken from AeroDataBox's own OpenAPI specs; both gateways answer the real path (API.Market 400 "no key", RapidAPI 401). Separate key and separate monthly count per provider (aviationstack's existing count kept); requests spaced 1.1 s for the 1 req/s limit; 204 → not found, 401/403 or a key message → auth failed, 429 → quota. |
| L3 Galaxy news | ✅ | **Galactic Wire** on QuantumEffect's third page: five fictional stories a day, one per desk (Factions, Limbo Traffic, Trade, Flux & Science, The Street), set in the Quantum Effect universe as defined by that game's `QE_DESIGN_BIBLE.md` and `data/factions.lua` (Quantum Limbo, flux storms, corruption and stabilizers, quantumizing, the seven factions). Written through the insight chain as JSON (parsed defensively; prose falls back); offline edition assembled from setting-true templates seeded by the date. One model call a day at most. Opens in the news reader under its own title; labelled "Fiction · Quantum Effect universe". |
| L4 Illustrations | ✅ | One lead picture per Galactic Wire edition, kept as a file (`files/galactic_wire/`), captioned with who drew it. The chain is tried in order: **ComfyUI on the user's PC** (free; SDXL/SD1.5 checkpoint graph via `/prompt` → `/history` → `/view`; picks a checkpoint automatically, skipping refiners and 3D models) → **Gemini `gemini-2.5-flash-image`** (paid; off by default; monthly cap 10/30/60, counted before sending) → **on-device pixel scene** (skyline, planet, flux storm, Quantum Boy on a rooftop, scanlines; always works). Follows the Cosmic insight policy: "No AI" draws on-device only. It also shows in the reader above the lead story. Settings → **Galactic Wire pictures**. |

### L4 — how it was verified

- **On-device tier:** drew first because ComfyUI was not configured, and showed with an "ART · ON-DEVICE" caption.
- **ComfyUI tier:** ran live against this PC's ComfyUI through the emulator's host alias `http://10.0.2.2:8188`. It chose `sd_xl_base_1.0.safetensors` by itself and drew sealed archive doors for "Aurelian Order closes its archives…" in about a minute. The picture showed in the panel ("ART · YOUR PC") and in the reader.
- **Bug found by the live test:** `HttpUrl` adds a trailing slash, so requests went to `//object_info` and got a 404. The reason shown was only "IllegalStateException". Fixed, and reasons now carry the message.
- **Gemini tier:** not called live, because it is paid and there is no key on the emulator. Its logic is covered through the chain tests.

**Latent bug fixed on the way:** the network security config blocked all plain HTTP, so the existing **local-model tier could never reach `http://…:11434`**. Plain HTTP is now allowed only to the user's own network (private, loopback, link-local and unique-local addresses, single-label and `.local`/`.lan`/`.home.arpa` names). This is enforced in code by `LocalCleartextGuard` on every HTTP client, including Coil's. Android's config can't express address ranges, so the guard does it.

Recommendation history: Gemini image generation has **no free tier** (checked against Google's pricing page; an earlier plan wrongly said it did). That is why it is opt-in and capped.

**Build state:** 203/203 unit (+5 `AeroDataBoxMapperTest`, +5 `GalacticWireTest`) · 19/19 instrumented · lint 0 errors · `assembleDebug` ✅
Test runner now also disables night dim (a run after 22:00 met the night face).

**Not verified:** a live AeroDataBox lookup (no key); a model-written Galactic Wire (no key on the
emulator — offline edition shown).

---

## Round 2 · Phase K — Richer content (2026-09-14)

| # | Status | Notes |
|---|---|---|
| K1 Open-Meteo weather | ✅ | **No API key any more.** Current conditions, "feels like", next 24 h (strip every 3 h), 6 days, chance of rain, UV, European AQI + PM2.5, sunrise/sunset. Forecast and air quality fetched in parallel; air quality failing never costs the forecast. City lookup via Open-Meteo place search, cached; device fixes named with the platform geocoder. OpenWeatherMap client, response type, test and Settings key removed; weather needs no key in the source status. CC BY 4.0 attribution on every detailed weather view and in Settings. Room v5 (cache only). |
| K2 Calendar timeline | ✅ | Today and tomorrow in running order, all-day first; the event in progress or next up is the focus with a live countdown ("now · 24 min left", "in 1 h 50 min"; HUD "T-01:20"/"T+00:11"). Past events faded/struck. Compact form on each theme's first page. |
| K3 Quantum Boy dances | ✅ | Nine frames extracted from `QuantumBoyJumpingJacks.png` (panel rules painted out at measured coordinates, keyed with the sprite skill's walk-and-agreement dekey, eroded to cut 1-px rule traces, body + halo kept, row 2 scaled up to match row 1's body height), `quantum_boy_dance_1..9`. Loops at ~6 fps only while something is playing and animations are on; stepped frames, no crossfade. |
| K4 Morning Edition | ✅ | Quantum Daily "Morning/Afternoon/Evening Edition" (italic lede), QuantumEffect "Briefing" (SITREP), Cosmic "Today's/Tonight's Almanac". Built only from cached weather, calendar, headlines and next alarm; the prompt lists the facts, forbids anything else, and quotes headlines as data with an explicit do-not-follow note (feed titles are untrusted text). New general `InsightProvider.write()` — model tiers send the prompt, the device tier composes offline — so it always has an edition. Cached per theme per part of day (≤3 model calls per theme per day; none on "No AI"); refresh button forces a new one. |
| K5 Bedtime & next alarm | ✅ | Next alarm from any clock app (`AlarmManager.nextAlarmClock`, no permission), updated on change: "Alarm 06:30 · wake in 7 h 20 min" on each theme's first page. **Night face** (Settings → Display, on with night dim): during the night window only a warm dim clock, date and next alarm on black, drifting a few dp each minute against burn-in; a tap shows the dashboard for two minutes. |

### Found along the way

- Forecast days are labelled by position, not date: Open-Meteo's days start at midnight *in the
  forecast's own time zone*, so for a city in another zone the first day read as yesterday.
- Compose UI tests run effects on a virtual clock, so `Thread.sleep` never advances a
  `delay()` — the night face could not be shown from a test and was verified in the real app.

### Verified on the emulator (real data: London forecast, a test calendar, an alarm 7 h ahead, a playing session)

All three themes' pages 1–2 with forecast, air quality, timeline + countdown, editions (offline tier:
no Gemini key or local model on the emulator), alarm lines, dancing mascot; the night face and tap
to wake. Test calendar removed afterwards.

**Build state:** 193/193 unit (+7 `OpenMeteoMapperTest`, +5 `DayTimelineTest`, +6 `MorningEditionTest`, +1 chain `write` test; −8 retired `WeatherResponseTest`) · 19/19 instrumented · lint 0 errors · `assembleDebug` ✅

**Not verified:** a Gemini- or local-model-written edition (no key on the emulator — the prompt and
fallback are unit-tested); the Settings weather **Test** button against Open-Meteo on the device.

---

## Round 2 · Phase J — Pages, time of day, two columns + device vitals (2026-09-14)

| # | Status | Notes |
|---|---|---|
| J1 Three pages per theme | ✅ | Quantum Daily: **A Front Page · B Weather & Almanac · C Reading Room** (full masthead on A, running heads inside). QuantumEffect: **Overview · Operations · Comms & Audio**. Cosmic: **Sky · Readings & Day · Dispatches & Audio**. Page dots on the right edge; swipe up/down past a page's end to turn it (left/right still changes theme; the first page still pulls to refresh). |
| I3 Two columns | ✅ | One shared `PagedDashboard`: at ≥720 dp wide, consecutive left/right sections pair into columns, full sections span. Verified on a simulated landscape tablet (≈1385 dp). QuantumEffect panels fill their column; Cosmic's wheel is capped at 440 dp so it fits landscape height. |
| J2 Auto-rotation | ✅ | Settings → Display → **Cycle pages** (on), every 1/2/5/10/15 min (5). Advances only after a full quiet interval since the last touch *and* the last change; never while the news reader is open. Verified: an untouched dashboard moved Overview → Operations after one minute. |
| J3 Theme by time of day | ✅ | Settings → Display (on). Quantum Daily sunrise→noon, QuantumEffect noon→sunset, Cosmic after sunset. Sun times computed on the device from location, else from the cached forecast, else 06:30/18:30; Settings shows today's timetable and its source. Applied at launch (verified: opened in QuantumEffect at 16:33); afterwards switches only at a boundary, after 60 s idle. A manual swipe holds until the next boundary, and survives rotation. |
| + Device vitals | ✅ | Battery (level, charging, temperature), free storage, connection type/strength/internet reachability, uptime — no permissions. Quantum Daily "The Household Report", QuantumEffect "Systems" HUD meters, Cosmic "Instrument Status". |

### Two crashes, both fixed at the cause

- **SlotTable `ArrayIndexOutOfBounds` on launch.** Initially read as a `VerticalPager` bug (the
  first stack pointed into its measure pass); removing the pager showed the real cause — a
  `return@Column` inside an inline layout lambda in the weather box, which this Compose compiler
  mis-groups. Rewritten without early returns. The custom page switcher stayed: it is smaller,
  needs no experimental API, and hands overscroll to pull-to-refresh deliberately.
- **Sunrise one day late.** The `ceil` form of the solar-day step picks the next day at a Julian
  noon; the London midsummer test caught it (now within 5 minutes of the almanac).

### Tests

- `ScheduleTest` (10): rotation timing and blocking, time-of-day slots incl. a no-afternoon winter
  day, manual override, London sun times, polar day, vitals formatting.
- Instrumented runner now turns time-of-day theming and rotation off, so on-screen assertions do
  not depend on the emulator clock. Now Playing tests open page 3 first.

**Build state:** 182/182 unit · 19/19 instrumented · lint 0 errors · `assembleDebug` ✅

**Not verified on a device:** real sunrise/sunset switching across a boundary (unit-tested, and the
launch-time switch was seen); a physical landscape tablet (simulated by rotation + density).

---

## Round 2 · Phase I — Tablet foundations (2026-09-14)

Plan and decisions for the round are in ROADMAP.md → "Round 2 — Tablet & enrichment".

| # | Status | Notes |
|---|---|---|
| I1 Keep screen on | ✅ | Settings → Display: **While charging** (default) / Always / Never. Verified on the emulator on AC power: Android reports QuantumSlate holding the screen. |
| I2 Night dim | ✅ | Default 22:00–07:00, editable. Lowers this app's window brightness and adds a scrim; the first tap only brightens it for two minutes (so it never presses a hidden button). Verified with a forced window. |
| I3 Two-column landscape | ➡️ moved into J1 | Both restructure the same dashboard code; doing them apart would refactor it twice. |
| I4 Screen saver | ✅ | `DashboardDreamService`, listed under Android's Display → Screen saver; the Display card links there. Opts out of the system clock/complications overlay. Verified: previews and renders without crashing. |
| I5 Flights over HTTPS | ✅ | aviationstack now serves the free plan over TLS (checked: the HTTPS endpoint answers with key errors, not a plan restriction). Base URL switched and the cleartext exception deleted — **no host is exempt from HTTPS now**. `https_access_restricted` maps to a plain message. **Needs the device:** confirm a lookup with the real key. |

### Screen saver: three things a service does not have

The dashboards were written for an activity. Running them in a `DreamService` crashed three
ways, each fixed at the root rather than special-cased:

1. `hiltViewModel()` requires an activity context. Dashboards now call `dashboardViewModel()`,
   which uses Hilt normally and a factory provided by the screen saver otherwise.
2. Permission buttons need an activity-result registry; the screen saver provides an inert one
   (it takes no touches, so nothing is ever launched).
3. `QuantumSlateTheme` cast its context to `Activity` to tint the status bar; it now skips that
   when there is no activity.

The emulator's screen-saver *preview* is blurred by SystemUI — the built-in Clock screen saver
is blurred identically — so the rendering was judged on content, not sharpness.

**Build state:** 172/172 unit (+5 `DisplayPolicyTest`) · lint 0 errors · `assembleDebug` ✅

---

## Full screen and the news reader — 2026-09-14

Device feedback on the previous build: **Now Playing works** (Spotify, with album art) and
**RSS works**. Requested: full screen, and a way to read more than the few headlines a widget
shows.

### Full screen

- Status bar and navigation buttons hidden ("immersive sticky": swipe in from an edge to show
  them briefly; they hide again on their own). Re-applied whenever the window regains focus,
  because Android restores the bars after any dialog, the shade or another app.
- Content may use the camera-cutout strip; dashboards now pad with `safeDrawing` insets
  (bars + cutout) instead of `systemBars`, so nothing lands under a punch-hole camera.
- **Settings → Appearance → Full screen**, on by default, applies immediately.

### News reader

- Every mode's headlines are tappable and open the article; a **"All N headlines ›"** link
  (QuantumEffect: "Open all N transmissions", Cosmic: "All N dispatches") opens a scrollable list.
- The reader is one overlay hosted above the pager, styled by the current mode (newsprint grey
  images in Quantum Daily, HUD colours in QuantumEffect, amber on night in Cosmic). It sits outside
  the pager's gesture surface, so reading never swipes modes or opens the widget sheet. Back
  returns article → list → dashboard.
- Article view: publisher and age, headline, picture, the feed's text as paragraphs, previous and
  next headline, and **Read full article** in a Custom Tab (in-app browser sheet; back returns).
  When a feed carries only a teaser, the view says so rather than implying that is the whole story.
- Parser: pictures from Media RSS, image enclosures, `itunes:image`, or the first `<img>` in the
  body (resolved against the article link); the fuller of `content:encoded`/`content` and
  `description` with paragraph breaks kept; up to 20 entries per feed, 60 kept for the list.
  Entity decoding order fixed (`&amp;` last). Relative times now read "37 min ago" rather than "0h ago".

### Verified

Emulator: full screen with no bars; reader list and article in all three modes with real NYT
images; Custom Tab intent reaches the browser (the emulator's Chrome stops on its own first-run
terms screen, not accepted). 167/167 unit (+6 parser) · 19/19 instrumented · `assembleDebug` ✅

**Not verified:** a tablet with a camera cutout in landscape; http-only feed images (blocked by the
HTTPS-only network policy, so such articles show without a picture).

---

## Now Playing replaces Spotify — 2026-09-13

User decision: **read on-device media sessions (any app), widened to cover radio**, rather than
host an HTTPS redirect page for Spotify sign-in. Playback location: "a mix of both" — music
played on the tablet, and Spotify on another speaker when the tablet's Spotify app controls it.

### What changed

- **Source:** `data/media/NowPlayingRepository` follows Android's active media sessions — push,
  not poll, so no network, key, account, background work or quota. It picks a playing session
  over a paused one (a paused one is shown only when nothing plays, so it can be resumed), and
  exposes play/pause, previous, next, and the playing app's launcher.
- **Permission:** Android lists other apps' sessions only to an enabled notification listener.
  `MediaNotificationListener` exists for that grant and reads no notifications. Settings has a
  **Now Playing** card that opens QuantumSlate's own switch directly (list screen as fallback),
  says plainly that Android's warning covers all notifications, and explains the **Android 13+
  "restricted setting"** block that sideloaded APKs hit (App info → ⋮ → Allow restricted settings).
- **Radio:** live streams show no progress bar ("● LIVE SIGNAL" / "Broadcasting live"); the common
  radio form "Artist - Title" in a single title field is split only when no artist is given.
- **All three modes render it:** Quantum Daily gains an **On the Wireless** column (monochrome art;
  shown only when there is something to print), QuantumEffect's **Audio** panel (pixel-sharp art,
  ticking stat bar), Cosmic's **Cosmic Audio** frame. Tapping the title opens the source app.
- **Removed:** Spotify OAuth (`data/remote/spotify/`), `SpotifyRedirectActivity` and its
  `quantumslate://` intent filter, `SpotifyRepository`, the Spotify Web API service and models,
  Spotify polling in the worker and real-time service, and the unused `androidx.browser` dep.
  The `spotify_track` Room table and the `SPOTIFY` widget id stay, so stored layouts survive.
- **Manifest:** a `<queries>` launcher intent so the playing app can be named and opened on
  Android 11+.

### Found along the way

- **No instrumented test had actually run on this emulator.** Espresso 3.5.1 calls a hidden
  `InputManager.getInstance` that API 36+ removed, so every Compose UI test failed before
  reaching the app. AndroidX Test bumped to runner/rules 1.7.0, ext-junit 1.3.0, Espresso 3.7.0.
- Then **every activity test crashed on launch**: `MainActivity` now schedules work, and the Hilt
  test application never initialised WorkManager. `HiltTestRunner` initialises it.
- Five older instrumented tests had drifted from the app (two modes → three; retired modes now
  fall back to the default; the mode indicator moved outside the scroll area; an unsynchronised
  back press). Updated to the current behaviour — the app was checked by hand first; it was right.
- **TextButtons used the system font** in all shipping modes (`labelLarge` was never defined).
  Defined per mode, which fixes Save/Cancel/"Android settings"/"App info" everywhere.
- Cosmic and Quantum Daily had no bottom clearance, so the last row's controls — now Now
  Playing — sat under the pinned mode indicator at full scroll. Added, as QuantumEffect had.

### Verified

- Emulator: grant flow from the dashboard prompt → Settings card → system switch → back shows
  **On**, no crash. A real `MediaSession` (live radio, then a timed track with art) rendered in
  all three modes, screenshots checked.
- `NowPlayingSessionTest` (instrumented): a published session appears on the dashboard and the
  **Pause button reaches the session's callback**.
- `NowPlayingTest` (unit, 11): session choice, radio title splitting, position extrapolation.

**Build state:** 161/161 unit · 19/19 instrumented (API 37 emulator) · lint 0 errors · `assembleDebug` ✅

**Not verified:** a real third-party player or radio app on the device (the emulator's Chrome and
YouTube Music need their terms accepted on first run, which was not ours to accept), and the
Android 13+ restricted-setting path, which only a sideloaded install triggers.

---

## Device Round — RSS, flights, Spotify, 2026-09-13

### RSS: no feed had ever loaded — fixed and verified

`ApiClient.getRssApiService(feedUrl)` built a Retrofit client per feed with **the feed URL as
its base address**. Retrofit requires a base address to end in `/`; feed URLs essentially
never do (`https://www.aljazeera.com/xml/rss/all.xml`). Building the client threw before any
request was made, and `fetchAndCacheNews` handled only `onSuccess`, so the failure vanished and
the widget showed nothing. Confirmed on the emulator: with feeds configured, a refresh
produced **no HTTP request at all**.

`FeedFetcher` now fetches feeds with OkHttp directly, follows redirects, sends a browser-like
User-Agent, and parses with external entities disabled (feed URLs are user-supplied, so XXE is
a real concern). Per-feed failures are collected and shown ("aljazeera.com: HTTP 403") instead
of an empty widget. The Retrofit path was removed so it cannot be reused.

**Verified:** Al Jazeera and NYT both `200`, real headlines rendered.

### Flights: "two per refresh" not reproduced — but a real quota leak found

Measured on the emulator: **one request per refresh per tracked flight**, and the in-app
counter matched the requests made exactly (3 made, 3 counted). No code path doubles a request.

The leak: a **failed** lookup (unknown flight, rejected key) caches nothing, and
`FlightPollingPolicy.shouldPoll(null)` treats an uncached flight as never fetched — so it was
retried on every refresh and, now that background updates actually run, every 15-minute tick.
Up to 96 requests a day for an answer that cannot change.

Fixed: failures record a retry time (`retryDelayAfter`: 6h for not-found or rejected key, 12h
for exhausted quota, 15 min for network trouble); automatic refreshes honour it, an explicit
refresh still goes through, and saving a new key clears it. **Verified:** one request at launch,
then three refreshes spent zero (previously one each, indefinitely). Flight failures are also
surfaced instead of showing an empty widget.

A **recent-requests log** now appears on the Flights card in Settings — each entry records the
time, flight and trigger ("dashboard refresh", "flight refresh button", "background update") —
so a quota that drops unexpectedly on the device can be traced to a specific action.

**Still open:** why the device shows two. Candidates in order: two flights tracked (legitimately
two per refresh); a failing flight retried by more than one path (fixed above); or
aviationstack's own dashboard counting differently from requests made. The log will say which.

### Spotify: sign-in cannot work as built

Two problems. **Connect is disabled until a Client ID is saved**, which is why tapping it did
nothing, and the screen did not say so. More fundamentally, **Spotify no longer accepts our
redirect**: its current rules allow only HTTPS or a loopback address, and custom schemes such as
`quantumslate://spotify-callback` are reported rejected as "insecure redirect URI" since April
2025. No configuration on the user's side can fix that. Replaced — see the next section.

**Build state:** 149/149 unit tests (+5 `FlightRetryPolicyTest`) · lint clean · `assembleDebug` ✅

---

## Settings Redesign — 2026-09-13

User decisions: **status + source cards**, **styled to match the mode it was opened from**,
**feeds and flights managed in Settings**. Every flow below was driven on the Pixel_10a
emulator, not just compiled.

### Structure

Organised around "why isn't this widget working, and how do I fix it?":

1. **Sources** — one status row per source (Ready / Needs attention / Not set up) with a
   one-line reason; tapping a row scrolls to its card. Headline counts only real problems, so
   unused optional sources do not read as faults.
2. **Source cards** — Weather (key, device-location or city, a real **Test** through the same
   resolver the dashboard uses), Calendar, Flights (key, request budget, tracked list with
   remove), News (feed list with remove), Spotify.
3. **Cosmic insight**, **Appearance**, **Updates**, **About** (version, budget, clear cache,
   remove all keys — both behind confirmation).

Row titles use the mode's own vocabulary (`ModeVocabulary`), so in the cosmic mode the rows
read "Observing Conditions", "Missions", "Dispatches" — matching the widgets they fix.

### Styling without the multiplier

Settings follows the mode it was opened from. Every control is written **once**, against the
colours and typography `QuantumSlateTheme` already provides per mode; `SettingsStyle` carries
only what a colour scheme cannot express — the card frame (newspaper double rule, HUD
`QePanel`, night card) and status colours. Adding a mode means one `settingsStyleFor` branch.

### Defects fixed as part of it

| Defect | Fix |
|---|---|
| **`scheduleUpdates()` had no caller** — update mode never applied | `MainActivity` calls `ensureScheduled()` (KEEP, so recreation does not restart the period); Settings calls `reschedule()` (CANCEL_AND_REENQUEUE) on mode or time change |
| "Daily" was a one-shot request | All modes are periodic work; daily is 24h with an initial delay to the chosen time |
| **No city field existed** | City field added; persists and feeds `WeatherLocationResolver` |
| Free-text time, `split(":").map { it.toInt() }` | Material time picker; `parseDailyTime` falls back on any malformed stored value |
| **Dark Mode affected no shipping mode** (only retired Minimalist had a dark palette) | Control removed rather than relabelled |
| Endpoint and model name masked as passwords | Non-secrets shown in full; only keys and tokens are masked, with a show toggle |
| Raw enum names, "Select option" dialog | Human labels with battery cost per update mode |
| `←` text back button | `IconButton`, 48dp, "Back" |
| "Grant access" dead after two denials | Every permission prompt also offers "Android settings" |
| Edit dialogs opened unfocused | Field focused on open |

### Two more crashes, found only because the scheduler was finally wired

Real-time mode had never run, so neither had fired:

1. **`CannotPostForegroundServiceNotificationException`** the first time real-time started.
   `createNotificationChannels()` **had no caller** — no channel had ever existed, so beyond
   this crash every notification the app posted (flight delays, weather warnings) was silently
   dropped. Channels are now created in `QuantumSlateApplication.onCreate()`, and again in the
   service before `startForeground`.
2. **`ForegroundServiceStartNotAllowedException`** risk: starting the service is now
   `startIfAllowed`, which returns false instead of crashing when Android refuses a
   background start.

The battery-cost notice was also invisible: posted before the notification permission was
granted (never re-shown), and deferred up to 10s by Android 12+. Choosing "Every minute" now
requests `POST_NOTIFICATIONS`, re-applies the mode on grant, and the notice uses
`FOREGROUND_SERVICE_IMMEDIATE`. **Verified visible in the shade.**

### Verified on the emulator

Crash state recreated → Settings opens with the keys-reset notice · all three modes render
in style · status row jumps to its card · feed removed → "No feeds" · city saved and survives a
force-stop · "Every minute" → permission dialog → service running → notice visible ·
"Once a day" → service stopped · no entries in the crash buffer throughout.

**Build state:** 144/144 unit tests (+21 `SourceStatusTest`, covering every branch and the
malformed-time cases that used to crash) · lint clean · `assembleDebug` and
`assembleDebugAndroidTest` ✅

---

## Settings Crash — root cause found, 2026-09-13

Reported on the physical device: crash on opening Settings, and on tapping "grant access".
USB debugging was unavailable, so the crash was **reproduced on the Pixel_10a emulator by
recreating the device's likely state** rather than guessed at a third time.

### Root cause

`javax.crypto.AEADBadTagException` in `EncryptedSharedPreferences.create()`.

The credentials file's keyset is sealed by a key in the AndroidKeyStore. That key is bound to
the install: never backed up, destroyed on uninstall. Auto Backup *does* restore the
preferences file onto a reinstall. The restored file cannot be decrypted, `create()` throws,
and because a failed `lazy` retries on every access, **every read of any key crashes for as
long as the file exists**.

Reproduced exactly: save a key, copy the file off, uninstall, reinstall, restore the file,
open Settings. Trace:

```
AEADBadTagException
  at EncryptedSharedPreferences.create
  at PreferencesManager.getEncryptedPrefs
  at PreferencesManager.getSpotifyRefreshToken
  at SpotifyAuthManager.isConnected
  at SettingsViewModel.refreshSpotifyState
  at SettingsScreen.kt:55  (LaunchedEffect)
```

The 2026-08-28 fix had wrapped `loadSettings()` — but a `LaunchedEffect` added in Phase C
reads the same store a moment later, outside that guard. Per-call-site guarding had already
failed once, which is why this fix moves to the source. The earlier advice to uninstall before
installing is the likeliest trigger on the device.

### Fix

1. **`PreferencesManager` opens the encrypted store defensively.** On failure it deletes the
   undecryptable file and the master key and creates a fresh store. Nothing in such a file is
   recoverable, so keys are lost, but the app no longer crashes. `credentialsWereReset`
   records that it happened. If the keystore is unusable even with a fresh key, secrets fall
   back to app-private storage and `credentialsStoredUnencrypted` is set, to be surfaced in
   Settings rather than degraded silently.
2. **The trigger is removed.** `data_extraction_rules.xml` (Android 12+) and
   `backup_rules.xml` (11 and below) exclude the credentials file from cloud backup and device
   transfer. A reinstall now starts cleanly without keys.

**Verified on the emulator against the exact crashing state:** Settings opens, the store is
rebuilt, a newly saved key survives a force-stop.

### Also fixed: Settings unreachable from two of three modes

Quantum Daily (the default launch mode) and QuantumEffect applied no window insets. Their
Settings gear sat at y 95–158, under the status bar, where the system takes the touch.
`systemBarsPadding()` added to both; gear now at y 237–300 and Settings opens from all three
modes. This was step 2 of the previous session's recommendations.

### Found during the Settings review, not yet fixed

Held for the redesign because they rebuild those same sections:

| Defect | Effect |
|---|---|
| `UpdateScheduler.scheduleUpdates()` **has no caller** | Update frequency does nothing; background sync and the real-time service have never run |
| `saveLocation()` **has no caller** | No city field exists, yet the weather error and SETUP_GUIDE both tell the user to set one |
| Auto-update time is free text, parsed with `split(":").map { it.toInt() }` | Latent crash on any value like `8` or `8am`, reachable once the scheduler is wired |
| Local model endpoint and model name use the masked key field | A URL and `llama3.2` display as `••••••` |
| Dropdowns show raw enum names under "Select option" | `REAL_TIME`, `AUTO` |
| Back button is a `←` text glyph | No 48dp target, no accessible label |
| Fallback `SettingsUiState` defaults to `UiMode.MINIMALIST` | A retired mode |

**Build state:** 123/123 unit tests · lint clean · `assembleDebug` ✅

---

## Phases I–N — CosmicDaily merge (2026-08-31)

Third shipping mode added, plus the layer that makes a fourth cheap.

### Phase I — Ephemeris

`data/astro/`: `AstroMath`, `SolarCalculator`, `MoonCalculator`, `PlanetaryCalculator`,
`Zodiac`, `AspectCalculator`, `CompatibilityCalculator`, and `EphemerisRepository`. Planetary
positions from JPL approximate Keplerian elements; the Moon and Sun from Meeus. Everything
computed on the device — no key, no network, no model.

CosmicDaily's astrology could not be ported: its positions, phases, aspects and all twelve
horoscopes were literals frozen on the day it was generated. Only its derived functions were
real, and those were reimplemented against computed inputs.

**32 tests**, anchored on things that cannot be misremembered: equinoxes and solstices are
*defined* as solar longitudes 0/90/180/270; total solar eclipses are exact Sun–Moon
conjunctions; Mercury can never appear more than ~28° from the Sun. That last one is the real
test of the heliocentric-to-geocentric conversion — a longitude spot-check would not catch a
wrong Earth subtraction, but that bound breaks immediately.

Two bugs the tests caught:

- **Lunar series coefficients were 1000× too large.** Meeus tabulates them in units of 10⁻⁶
  degrees; they were entered as degrees. Every eclipse anchor failed until corrected.
- **The mean-motion test was itself wrong.** Sampling geocentric longitude annually aliases
  against Jupiter's 399-day synodic period, producing a 0.55°/yr phantom bias. Lengthened the
  baseline to 1850–2050 so the parallax residual averages out.

Tolerance held at ±0.5° of ecliptic longitude throughout.

### Phase J — Presentation lens

`ui/lens/`: `ModeVocabulary`, `WidgetPresentation`, `WidgetPresenter`, `WidgetFrame`.

This is the answer to why Minimalist and Data-Dense were retired on 2026-08-28. The data layer
was never the problem — one `DashboardViewModel` and one `DashboardUiState` have always fed
every mode from a single fetch per source. The cost was that each dashboard re-implemented
every widget's loading, empty, error and permission branches inline, and they drifted.

`WidgetPresenter` is pure: `(DashboardUiState, ModeVocabulary) -> presentation`, no I/O, no
Compose, unit-testable. `WidgetFrame` renders every non-content state once.

Also collapsed `WidgetType` and `DashboardWidget`, two parallel enums over the same seven
widgets, into one.

**J4 was deliberately not done.** Re-pointing the two existing dashboards at the lens is the
payoff, but its acceptance criterion is "renders identically to today" and those two files are
the only device-verified surface in the app. Deferred to a session with a device. The lens is
proven instead by the cosmic mode, which is built entirely on it.

### Phase K — Cosmic mode

`UiMode.COSMIC` added; `DASHBOARD_MODES`, `ModeIndicator` and the swipe gesture all derive
from `UiMode.shipping` and picked it up with no change. One branch in `DashboardPager`.

New: `CelestialZodiacWheel` (Canvas, bodies at computed longitudes, aspect chords weighted by
orb), `MoonPhaseVisualizer` (terminator drawn as a projected ellipse, not two offset circles),
`CosmicDashboard`, a cosmic palette and type scale.

The dashboard contains **no state branches of its own** — every one belongs to `WidgetFrame`.
It is roughly a third the length of the two dashboards that predate it.

Weather gained `clouds` and `sys.sunrise/sunset`, parsed from the response the app was already
fetching — the cosmic "observing conditions" reading costs zero additional requests. Schema
v3 → v4, destructive, consistent with existing precedent.

### Phases L, M, N — The insight chain

`data/insight/`: `InsightProvider` and typed `InsightResult`, then three tiers —
`TemplateInsightProvider` (device), `GeminiInsightProvider` (cloud),
`LocalLlmInsightProvider` (OpenAI-compatible server on the LAN) — walked by
`ChainedInsightProvider`.

**The deterministic tier was built first, before either model tier existed.** Built the other
way round it would have degraded into an "AI unavailable" placeholder. It composes readings by
slot-filling grammar over the *computed* sky — the sign's ruler, where that ruler sits, which
aspects are within orb of it, the lunar phase — with scores derived from aspect harmony and
seeded so they do not reshuffle on refresh. Because its inputs are the real chart, it cannot
invent a trine, which a model can.

The decisive fix over CosmicDaily's implementation: **typed results**. Its client caught every
exception and returned the error text *as the oracle's answer*, so no caller could distinguish
success from failure and no second tier could ever have run. `InsightResult.Unavailable` is
the precondition for the whole fallback. Cloud timeouts cut from 60s to 10s — with two working
tiers underneath, a minute of spinner is worse than no fallback.

The Gemini key moved to `EncryptedSharedPreferences`. CosmicDaily supplied it through the
secrets Gradle plugin, which bakes it into `BuildConfig` and ships it inside the APK; this app
still ships with no keys.

**15 tests** covering the fallback order, the privacy policy switch (a disallowed tier is never
*contacted*, not merely ignored), a tier that throws, and the deterministic tier answering for
all twelve signs across a year of skies.

### Fixed in passing

`WeatherRepository.toDomainModel()` dropped `humidity` and `windSpeed` when reading from the
cache. Both were being written and neither read back, so every cached render showed zero for
both. Found while adding cloud cover to the same mapping.

### Verified

| Check | Result |
|---|---|
| `./gradlew testDebugUnitTest` | ✅ 123 tests, 0 failures (was 61) |
| `./gradlew lintDebug` | ✅ no errors |
| `./gradlew assembleDebug` | ✅ 22.0 MB |
| On a device | ❌ **not attempted** |

## Device Test — Cosmic Mode, 2026-09-05

First run on hardware. Reported: "crashes when I try to enter settings, or grant access."

Reproduced on a Pixel_10a emulator (fresh install). **The crash did not reproduce** — Settings
opens, readings generate, the chain falls back to the offline tier correctly. Two real defects
were found instead, both of which make Settings *unreachable* from this mode, which is the
symptom described:

### 1. The header rendered underneath the status bar

Confirmed from the view hierarchy, not by eye: the settings button was laid out at
`[933,74][996,137]` while the status bar occupies roughly `0..100`. Most of its touch target
belonged to the system, so tapping the gear did nothing. The clock above it was hidden
entirely.

Cause: Android 15+ draws apps edge to edge whether they opt in or not, and
`QuantumSlateTheme` paints an opaque status bar over whatever is beneath. `CosmicDashboard`
put its header at the very top of a scrolling column with only 16dp of padding, so the header
landed under the bar. Fixed with `systemBarsPadding()` on the scroll container; the gear now
sits at `[933,216][996,279]` and opens Settings.

**The other two dashboards have the same latent exposure** — no dashboard in the app applies
window insets. They get away with it today because neither places a control in the top ~100px.
Worth fixing when Phase J4 re-points them at the lens, with a device to hand.

### 2. "Grant access" on the calendar widget was inert

`CosmicDashboard` never wired `rememberCalendarPermissionRequester`; the action only re-ran
the load, which re-detected the same missing permission and changed nothing on screen. Both
permission requesters are now wired, and the weather widget's single action routes by state —
permission dialog when blocked on permission, Settings when blocked on a missing key.

Verified on the emulator: both buttons now raise the system permission dialog.

### Still outstanding

The reported **crash** is unexplained. It did not occur on a fresh install with permissions
both granted and denied. The most likely untested difference is an **upgrade over an existing
install**, where the Room schema moves v3 → v4 and older preferences are already stored.
A stack trace from the failing device is needed:

```
adb logcat -b crash -d
```

---

### Recommended next steps

In the order they should be taken.

**1. Close out the unexplained crash — blocking, and cheap.**
Install the current debug APK on the physical device and either confirm the two fixes resolved
it, or capture `adb logcat -b crash -d`. Everything below is easier once it is known whether
there is a third defect or only the two already fixed. The untested difference is an upgrade
over an existing install (Room v3 → v4, pre-existing preferences) — a fresh emulator install
never exercises that path.

**2. Apply window insets to the other two dashboards.**
No dashboard in this app applies them. Retro and QuantumEffect avoid the bug only by not
placing a control in the top ~100px, which is luck rather than design, and Android 15+ makes
edge-to-edge unconditional. One `systemBarsPadding()` each, best done alongside step 3 since
both touch the same files.

**3. Phase J4 — re-point Retro and QuantumEffect at the lens.**
Deliberately deferred on 2026-08-31 because its acceptance criterion is "renders identically to
today" and those two files were the only device-verified surface. That objection is now weaker:
the lens has been exercised on a device through the cosmic mode. Still wants a device to hand,
and step 2 folds into it for free.

**4. Phase O — docs and the offline test pass.**
`README.md` and `SETUP_GUIDE.md` do not yet mention the cosmic mode or the insight tiers.
`../TESTING.md` needs a scripted pass in airplane mode with no keys configured, asserting that
every cosmic feature still produces a reading and the badge reads `OFFLINE` — the requirement
the whole insight layer exists to satisfy, and the one most likely to regress silently.

**5. Optional, when there is appetite: on-device inference.**
The local tier currently speaks to an OpenAI-compatible server on the LAN. On-device
(MediaPipe, Gemma 3 1B) is a second implementation of the same `InsightProvider` interface —
no change to the chain, the view models or the UI. Only worth it if the tablet must be
standalone; budget a 0.5–2GB model download.

### Known gaps, recorded rather than fixed

- ~~Moonrise and moonset are unverified against an almanac.~~ **Closed 2026-12-06** —
  compared against the US Naval Observatory for three locations; worst residual 33 seconds.
- ~~`interpolateCrossing` divides by the altitude difference.~~ **Closed 2026-12-06** — the
  function is now total, and the degradation is pinned by a test.
- **The cosmic mode has no space-imagery widget.** NASA APOD was scoped as optional for v1 and
  was not built; it remains the only new network dependency the mode would ever need.

---

## Previous Status: 🟡 TWO-MODE PIVOT — awaiting device retest

**Last verified:** 2026-08-27 — clean build, 46/46 unit tests, lint clean, both APKs produced.

**Plan of record:** [ROADMAP.md](ROADMAP.md) — 8 phases (A–H). This file is updated at each
phase completion. Device test script: [TESTING.md](TESTING.md).

> **Note on earlier versions of this file:** this log once claimed "100% COMPLETE". That was
> not accurate — the project had never been compiled. The first build attempt surfaced 137
> Kotlin errors plus 8 resource-level blockers, and several items listed as delivered did not
> exist at all. Everything below records what was *verified*, not what was planned.

---

## Verified Build Status

| Check | Result |
|---|---|
| `./gradlew testDebugUnitTest` | ✅ 61 tests, 0 failures |
| `./gradlew connectedDebugAndroidTest` | 16 instrumented tests; run on device/emulator (CI job added) |
| `./gradlew lintDebug` | ✅ no errors |
| `./gradlew assembleDebug` | ✅ 21.6 MB, debug-signed |
| `./gradlew assembleRelease` | ✅ 4.3 MB (R8 + resource shrinking), unsigned without a keystore |
| Components in APK | ✅ MainActivity, MediaNotificationListener, TimeWeatherWidget, RealtimeSyncService (SpotifyRedirectActivity removed 2026-09-13) |
| Permissions | ✅ 9, all used (was 12 — see Phase H) |
| Installed & run on device | ✅ First device test 2026-08-27; 4 issues found and fixed (see below) |

Build environment: JDK 17, AGP 8.2.0, Gradle 8.2, Kotlin 1.9.20, compileSdk 34, minSdk 24.

---

## Device Test Round 1 — 2026-08-27

Four issues reported. All fixed. **Two were mistakes I introduced.**

### 1. Weather never asked for GPS, and didn't work when enabled

Two compounding faults:

- **`getLocationEnabled()` was a fifth dead setting** — read only to render its own switch,
  acted on by nothing. Toggling it changed no behaviour whatsoever.
- **I removed the location permissions in Phase H**, having verified no code read device
  location. That verification was correct but the conclusion was wrong: the *feature* was
  missing, not the permission. Removing it cemented the gap instead of exposing it.
- The fallback was also silently wrong: with no city set, weather requested **New York**
  (`40.7128, -74.0060` hardcoded), so a misconfigured app looked like a working one.

Now: `DeviceLocationProvider` reads the last known fix via the platform `LocationManager` —
no Play Services dependency, and no GPS radio wake-up, which matters for a device sitting on
a desk all day. Resolution order is device location (when opted in *and* granted) → typed
city → an explicit error naming what to do. The weather widget shows a **Grant access**
button when it is blocked purely on permission, and re-fetches on grant. Both coarse and
fine are requested together because some devices only return a fix from the GPS provider.

### 2. Could not scroll in Minimalist or Data-Dense

**None of the three Bible dashboards had `verticalScroll` at all** — only QuantumEffect did.
Any content taller than the viewport was simply unreachable. Minimalist additionally used
`Arrangement.Center`, which clips at *both* ends inside a scroll container; changed to `Top`.

### 3. RSS feeds other than the BBC one failed

Two causes:

- **No `User-Agent` header.** rss.app, Cloudflare-fronted sites and several news outlets
  return 403 to OkHttp's default UA. A conventional UA is required in practice.
- **The parser only understood RSS 2.0 `<item>` and one date format.** Atom feeds produced
  zero entries and surfaced as "No articles found in feed" — indistinguishable from an empty
  feed rather than an unsupported one.

New `FeedParser` handles RSS 2.0 and Atom, reads Atom's `<link href>` (preferring
`rel="alternate"` over `rel="self"`, which points at the feed rather than the article),
strips HTML from descriptions, and accepts nine date formats. Covered by **15 new tests**.

### 4. Each refresh consumed 2 quota

aviationstack's free tier is HTTP-only. When the host answers with a redirect to HTTPS,
**OkHttp follows it automatically and the provider bills both requests**. The budget also
recorded *before* the call, so our meter said 1 while they charged 2 — the counter was
lying, which is worse than the double-spend itself.

Fixed with a dedicated flight `OkHttpClient`: `followRedirects(false)`,
`followSslRedirects(false)`, `retryOnConnectionFailure(false)` — a transparent retry would
double-bill too. Counting moved into `FlightRequestCounter`, an interceptor that increments
on each *actual* call to the aviationstack host, so the meter now matches what they charge.

### Also settled

- **F7 certificate pinning — user approved the recommendation against it.** Closed.

---

## Scope Change — two modes, 2026-08-28

**Narrowed from four dashboard modes to two: Quantum Daily (1950s newspaper) and
QuantumEffect.** Minimalist and Data-Dense are retired.

### Why

The four modes differed in *skin*, not function — all showed identical data. Meanwhile the
mode count acted as a direct multiplier on the defect class that has caused most of this
project's bugs: something wired in one place and not another. The scrolling bug is the
clearest case — `verticalScroll` was added to QuantumEffect when it was written and never
back-ported to the other three, which is arithmetic more than carelessness.

Quantum Daily was chosen as the anchor because Quantum Boy is atomic-age 1950s art and looks
native there; because the widgets map onto editorial structure (forecast box, social
calendar, headlines, arrivals board) rather than being panels in different colours; and
because "a dashboard as your personal newspaper" is a product concept rather than a theme.
QuantumEffect is kept for visual contrast and as the seed of a future spin-off.

### How it was done safely

- `UiMode` keeps all four values but each now carries `isShipping`. Retired modes stay in the
  enum so the unreferenced dashboards still compile, while `UiMode.shipping` is the single
  source of truth for navigation, the Settings dropdown, and the mode indicator. **Without
  that split, Settings would have offered modes that navigate nowhere — the exact
  dead-setting bug class hit five times already.**
- `getDefaultUiMode()` resolves a stored retired mode to the default rather than stranding
  the user on a dashboard that no longer exists.
- `RETRO` renamed to `QUANTUM_DAILY`. The enum hardening added the same day means a stored
  `"RETRO"` or `"MINIMALIST"` degrades to the default instead of crashing.
- `MinimalistDashboard.kt` and `DataDenseDashboard.kt` remain in the repo, unreferenced. R8
  strips them from release builds, so they cost nothing at runtime.
- Mode dots now announce their mode by name ("Quantum Daily dashboard") instead of
  "mode N of 4"; instrumented tests assert the shipping set is exactly these two.

---

## Settings Crash — partial fix, 2026-08-28

Reported: the app crashes on tapping the Settings gear. **Root cause not yet confirmed — no
stack trace available.** Two latent crashes on that path were found and fixed, either of
which could be responsible:

1. **Unguarded `Enum.valueOf()` on persisted strings.** `getUpdateMode`, `getDarkMode` and
   `getDefaultUiMode` all parsed stored preferences with `valueOf`, which throws on any
   unrecognised value. Since those strings are user data that any build could have written,
   this was a crash by construction. Now parsed defensively with a fallback.
2. **`loadSettings()` had no error handling.** It touches `EncryptedSharedPreferences`, which
   fails outright if the keystore entry no longer matches the stored file — an in-place
   reinstall is enough. Settings now degrades to defaults rather than crashing the one screen
   that could fix the problem.

**Still needs confirming on device.** If it recurs, capture:
`adb logcat -c && adb logcat AndroidRuntime:E *:S`

---

## Bug-Class Audit — 2026-08-27

After four issues surfaced on the first device test, swept the codebase for more instances of
the three patterns that produced them. **Found five more, three of them serious.**

### Pattern A — settings stored but never read

Enumerated every `PreferencesManager` getter and checked for a consumer outside the Settings
screen's own display code. Seven were unconsumed.

**The serious one: changing update frequency has never done anything.**
Settings wrote to key `update_mode`; `UpdateScheduler` read key `update_frequency`. Two
different keys. And even had they matched, `UpdateMode.REAL_TIME.name.lowercase()` is
`"real_time"` while the scheduler compared against `"realtime"` — **two independent reasons
it could never work**. Ambient mode never activated, and the Phase F real-time foreground
service would never have started (TESTING.md step 12.1 would have failed).

Fixed by giving `UpdateScheduler` the typed `UpdateMode` enum, so string drift is now
impossible. Also removed, as duplicates that made the drift possible:
`getUpdateFrequency`, `getFlightApiApiKey` (duplicate of `getFlightApiKey`),
`getMascotAnimationsEnabled` (duplicate of `areMascotAnimationsEnabled`),
`getSpotifyClientSecret` (unused — PKCE needs no secret, and storing one is a liability),
`getCustomRssFeeds`, `getEnabledWidgets`, `getWidgetOrder`.

`getWidgetOrder()` was also a latent data-corruption bug: it used the **same `widget_order`
key** as the new `WidgetLayout` but with comma separators instead of pipes.

**Audit now returns zero unconsumed settings.**

### Pattern B — missing scroll containers

Swept every screen. All four dashboards and Settings now have a scroll container; no others
were missing one.

### Pattern C — silent fallback to a hardcoded default

Three more instances beyond the NYC one already fixed:

| Site | Fault |
|---|---|
| `DashboardUpdateWorker` | Read `getLatitude()` — **a preference nothing ever wrote** — falling back to New York. Every background sync fetched NYC weather and **overwrote the user's cached local weather**, since all paths write the same row. |
| `RealtimeSyncService` | Passed `0.0, 0.0` — the Gulf of Guinea. My own code from Phase F. |
| `WeatherViewModel` | Hardcoded New York outright. |

All four call sites now go through one `WeatherLocationResolver`: device location (opted in
*and* granted) → typed city → an explicit failure naming what to do. The unused
`latitude`/`longitude` preferences were removed.

---

## Phase Log

### ✅ Phase A — Make the app reachable (complete 2026-08-26)

The root cause of the failed device test: there was no navigation, so Settings was unreachable,
so no API key could be entered, so every data widget failed closed.

| # | Task | Outcome |
|---|---|---|
| A1 | Navigation Compose host (`dashboard` / `settings` routes) | ✅ `ui/navigation/QuantumSlateNavHost.kt` |
| A2 | Swipe-mode state hoisted so it survives navigating to Settings and back | ✅ `rememberSaveable` in the nav host |
| A3 | Gear icon, top-right, on all three dashboards (Bible §3) | ✅ all 3 dashboards |
| A4 | `SettingsScreen` wired into the graph with working back | ✅ was previously dead code |
| A5 | `SettingsViewModel` audited | ✅ sound; all 9 save paths verified against `PreferencesManager` |
| A6 | Mode indicator (3 dots) so swipe position is legible | ✅ `ui/components/ModeIndicator.kt`, tappable, 48dp targets |

**Extra fix found during A5.** `DashboardViewModel` loads its data once in `init`. Entering an API
key and navigating back would have left every widget showing the failure it cached *before* the key
existed — the app would have looked just as broken as before. Settings that invalidate fetched data
(both API keys, location toggle, mascot character) now signal the dashboard to refresh on return.
Update-mode/time changes deliberately do **not** trigger a refetch, because that costs real API
quota against the 100 req/month flight tier.

Also: `MainActivity` now honours the Bible §5 "default UI mode on launch" setting, which was
previously stored but never read.

**Build state:** `assembleDebug` ✅ · `lintDebug` ✅

### 🟡 Phase B — Widget completeness (6 of 7 complete, 2026-08-26)

| # | Task | Outcome |
|---|---|---|
| B1 | Build the Calendar widget | ✅ `ui/components/CalendarWidget.kt` — colour-coded per source calendar, distinct permission state |
| B2 | Place every widget on every mode | ✅ Calendar added to all three; **two hardcoded placeholders removed** (see below) |
| B3 | Wire `onAddData` so "+" actually renders | ✅ flights + news |
| B4 | Add-flight dialog | ✅ `ui/components/AddItemDialogs.kt`, with format + duplicate validation |
| B5 | Add-RSS-feed dialog | ✅ same file; requires `https://` per Bible §12 |
| B6 | Pull-to-refresh on all modes | ✅ hosted once in `DashboardPager` rather than triplicated |
| B7 | Long-press widget config sheet | ⏭️ **Deferred to Phase F**, to be built together with F3 (widget enable/disable) — they share the same per-widget state, and building them separately would mean writing that state twice. |

**Two hardcoded placeholders were the real reason no calendar appeared.** Data-Dense contained a
literal card reading "No events", and the Retro dashboard a literal "No events scheduled" — neither
was connected to anything. Both now render real data.

**The "+ does nothing" symptom had two independent causes**, both fixed: the flight widget's
`onAddFlight` was an empty lambda `{ /* Add flight dialog */ }`, *and* the empty-state message said
"Tap + to add one" while `onAddData` was null, so no "+" was ever drawn in that state.

**Calendar DAO corrected.** `getUpcomingEvents()` had no time filter — it returned the three
oldest rows in the table, so once any event was cached the widget would have shown expired events
forever. Now filters on `endTime >= now`.

Also pulled forward from Phase C: `CalendarRepository` (C1) and the runtime-permission plumbing
(C2), because the widget could not be built or tested without a data source behind it.

**Build state:** `assembleDebug` ✅ · `lintDebug` ✅

### ✅ Phase C — Data sources (complete 2026-08-26)

| # | Task | Outcome |
|---|---|---|
| C3 | `FlightDataSource` interface + aviationstack implementation | ✅ `data/remote/flight/` — swapping providers is now one DI binding |
| C4 | Adaptive flight polling + monthly request budget | ✅ `FlightPollingPolicy`, `FlightRequestBudget` |
| C5 | Weather path audited end-to-end | ✅ endpoint, DTO and mapping verified against the OpenWeatherMap contract |
| C6 | Spotify OAuth 2.0 | ✅ PKCE flow, Custom Tabs, redirect activity, auto-refresh, Settings UI |
| C7 | RSS path audited | ✅ **found and fixed a guaranteed crash** (below) |

#### ⚠️ aviationstack free tier is HTTP-only — this required a security exception

aviationstack gates HTTPS behind its paid plans. Android has blocked cleartext by default
since API 28, so on a free key **the flight widget could never have connected at all**.

Added `res/xml/network_security_config.xml` permitting cleartext for `api.aviationstack.com`
**and no other host** — every other domain still requires TLS. This is a real, if
provider-imposed, weakening of Bible §12 and should be removed if the account is upgraded or
the app moves to a provider that serves TLS on its free tier.

The existing flight code was also written against **AviationEdge's** response shape, not
aviationstack's, so it would have failed to parse regardless. New DTOs and mapper added.

#### The Bible's 5-minute flight polling is not achievable — and did not need to be

Bible §4 asks for 5-minute polling on active flights: 288 requests/day/flight, ~8,600/month,
against a free tier of 100. `FlightPollingPolicy` preserves the *intent* — timely data when it
matters — by concentrating requests where status actually changes: daily while a flight is far
off, every 15 min from 3h before departure until 2h after arrival, and **nothing at all** once
landed/cancelled/diverted. That is roughly 20 requests across a flight's entire lifecycle.

`FlightRequestBudget` counts requests per calendar month and holds back a 5-request reserve, so
the app stops before the provider does. On quota exhaustion it serves stale cached data rather
than erroring — an old departure time beats an error message, and staleness is already flagged.
Remaining allowance is exposed on the UI state.

#### Two more latent bugs found and fixed

- **RSS would have crashed on first fetch.** `getRssFeed` was annotated `@GET(".")` *and*
  `@Url`. Retrofit rejects that combination outright with "@Url cannot be used with @GET URL".
  The RSS widget could never have loaded a single article.
- **API credentials were being written to logcat.** `ApiClient` used
  `HttpLoggingInterceptor.Level.BODY`, which logs full URLs and bodies — meaning the
  OpenWeatherMap key, the flight `access_key`, and the Spotify bearer token. Bible §12 forbids
  logging sensitive information. Now `BASIC` in debug, `NONE` in release.

#### Spotify notes

Uses **Authorization Code + PKCE**, not the classic flow: a mobile client cannot keep a client
secret, and shipping one in the APK would expose it to anyone who unzips the app. Consent opens
in a **Custom Tab** rather than a WebView, so credentials never enter the app's process. Token
refresh is mutex-guarded so concurrent widget loads cannot each spend the refresh token, and a
rejected refresh clears stored credentials rather than retrying a credential Spotify has already
refused. `clearSpotifyTokens()` added to `PreferencesManager`, plus token-expiry storage.

**Requires setup:** register `quantumslate://spotify-callback` as a Redirect URI on the Spotify
developer dashboard, then enter the Client ID in Settings → Spotify.

**Build state:** clean `assembleDebug` ✅ · `lintDebug` ✅

### ✅ Phase D — Mascot: Quantum Boy (complete 2026-08-27)

Replaced the 20 stub Lottie files (681-byte, single-shape placeholders) with real poses
extracted from the approved Quantum Boy reference sheets.

| Mood | Pose | Source sheet |
|---|---|---|
| NEUTRAL | Ready Stance | Jumping Jacks, row 1 frame 1 |
| HAPPY | Waving | Master Idle Pose |
| CONCERNED | Shoulders drop | Sleepy Sheet frame 2 |
| EXCITED | Peak Spread | Jumping Jacks, row 1 frame 4 |
| SLEEPY | rub eye → yawn → curled | Sleepy Sheet frames 3–5 |

#### Extraction notes (all boundaries measured, not eyeballed)

- **Sleepy frames 4 and 5 merged** into one 294px block — the sleep bubbles bridge the gap.
  Re-scanning at head height (only the standing figure reaches it) gave the true split.
- **Tolerance 26 ate the left arm** of the first NEUTRAL candidate: the pale sleeve is too
  close in value to the cream paper. NEUTRAL was switched to the Ready Stance, which sits on
  a plain panel with no measurement brackets — and whose right hand isn't smudged in the
  source art, unlike the Reference Sheet's front view.
- **Callout leader lines survived keying** as floating dashes. Cleanup removes components by
  *shape* (thin + elongated), not size, specifically so the **sleep bubbles and halo sparkles
  survive** — a "keep the largest component" pass would have deleted them. 4 rules removed,
  bubbles intact.
- **Scale is normalised per source sheet, not per file.** Normalising each pose to identical
  pixel height would inflate the curled sleeping pose to standing height; each sheet gets one
  factor from a standing reference, so the character never changes size when the mood does.
  All poses share a ground line.

#### Rendering

`ui/components/MascotWidget.kt` is **static at rest** — a dashboard sits on display for hours,
so a permanently looping mascot would redraw forever for no informational gain and blow the
Bible's <5%/day battery budget (§6). Motion is functional only: a mood change crossfades the
pose, and SLEEPY steps through its three drawn stages so "getting tired" and "fast asleep"
read differently. Everything else holds one frame. Honours the existing animations toggle,
and every mood carries a TalkBack description (Bible §13).

Mascot now renders on **all three modes** (previously Retro only): 96dp Minimalist, 72dp
Data-Dense, 120dp Retro.

#### Divergences recorded

- **Bible §7 asks for 4 mascot characters; only Quantum Boy ships.** Approved. The Settings
  character picker offered robot/cat/bird/creature — characters that never existed as real
  art — and has been replaced with a static identity row rather than left as a dead control.
- **CONCERNED reuses the "fatigue onset" pose.** The source sheet drew it as tiredness, so it
  reads as unhappy rather than specifically worried. Flagged to the user; pending dedicated art.
- **Bible §7 reactive accessories** (umbrella when raining, sunglasses when sunny) are not
  implemented — the base art has no accessory layers. Not faked.
- Lottie dependency removed; nothing uses it now.

**Build state:** clean `assembleDebug` ✅ · `lintDebug` ✅ · all 7 drawables verified in the APK

### ✅ Phase E — Visual design, 4 modes (complete 2026-08-27)

| # | Task | Outcome |
|---|---|---|
| E1 | Minimalist styling | ✅ 96sp thin display type, wider margins, essentials only |
| E2 | Data-Dense styling | ✅ monospace for numerics so columns align; tighter gutters and card padding |
| E3 | Retro Newspaper styling | ✅ Playfair masthead, thin rule + folio line (VOL. I / date / price), double separator rule |
| E4 | Vintage fonts actually applied | ✅ **see below — they never were** |
| E5 | Dark / Light / Auto | ✅ **see below — the setting did nothing** |
| — | QuantumEffect as mode 4 | ✅ new `QuantumEffectDashboard` + `QuantumEffectHud` |

#### The vintage fonts were never reaching the screen

`Typography.kt` declared every Retro style as `FontFamily.Serif` — the generic system serif —
so the six bundled vintage faces were compiled into the APK and never used. On top of that,
`RetroNewspaperDashboard` carried **18 hardcoded `fontFamily = FontFamily.Serif` overrides**
that would have defeated the typography even after it was fixed. Both are gone: real
`FontFamily` definitions now bind Playfair Display (masthead), Old Standard TT (headlines)
and Crimson Text (body), and the per-call overrides are removed.

#### Dark / Light / Auto was stored but never read

Every dashboard called `QuantumSlateTheme(uiMode = ...)` without passing `darkMode`, so the
parameter always fell back to its `AUTO` default. Choosing Light or Dark in Settings changed
nothing on screen. The preference is now carried on the dashboard state and threaded through
the pager into each mode's theme.

#### QuantumEffect (mode 4)

Palette ported **verbatim** from the Quantum Effect Design System's `tokens/colors.css`
(project `2d830ed5-…`) rather than approximated — void surfaces `#04060d`–`#161f36`, the
accent set (quantum-purple / teal / electric-blue / atom-gold / alert-red / success-green),
panel borders and the stat-bar ramps.

`ui/components/QuantumEffectHud.kt` ports two primitives from that system's `components/hud/`:
- **QePanel** — "dark, scanlined, corner-ticked", with `accent` recolouring title and ticks,
  matching the source contract including the `corners` opt-out.
- **QeStatBar** — gradient-filled resource meter over a dark track.

Widgets map onto the game's semantic roles: CHRONO (electric blue), ATMOS (teal), MISSION LOG
(purple), TRANSIT (gold), COMMS (teal), AUDIO (green). Flight status uses the hazard colour
scale. The remaining flight API allowance gets its own StatBar, since on a 100/month tier
that genuinely is operational information.

Swipe order is now Minimalist → Data-Dense → Retro → QuantumEffect. `UiMode` gained
`QUANTUM_EFFECT`; prefs and Room store this by name, so existing saved values stay valid.

#### Known substitution

The source system specifies **Orbitron** (display) and **Share Tech Mono** (UI). Neither is
bundled, so system monospace stands in, carrying the character through uppercase and wide
tracking (`--tracking-caps: 0.14em`) rather than the typeface. Dropping the real fonts into
`res/font` and repointing `QuantumMono` is a drop-in change.

**Build state:** clean `assembleDebug` ✅ · `lintDebug` ✅

### 🟡 Phase F — Bible compliance sweep (5 of 7 complete, 2026-08-27)

| # | Task | Outcome |
|---|---|---|
| F1 | Bind home widget to real weather | ✅ reads the same Room cache as the app; no more `--°` placeholder |
| F2 | Real-time mode + foreground service + battery warning | ✅ `work/RealtimeSyncService.kt` |
| F3 + B7 | Widget enable/disable, reorder, long-press config sheet | ✅ `WidgetConfigSheet`, `WidgetLayout` |
| F4 | Cache auto-expiry at 24h | ✅ **it did not exist at all** — see below |
| F5 | Accessibility | ✅ lint clean; 48dp targets, sp text, TalkBack descriptions |
| F6 | Performance targets | ⏳ **cannot be verified without a device** — see below |
| F7 | Certificate pinning | ⚠️ **deliberately not implemented** — see below |

#### Cache expiry never existed

`CacheManager` classified data as FRESH/STALE/EXPIRED for *display*, but nothing ever
deleted anything. The database grew without bound and expired rows could resurface
indefinitely. `data/local/CacheExpiry.kt` now purges on app start and before every
background sync. Weather and Spotify expire by age (24h); calendar events and flights expire
by their own end/arrival time plus a 6h grace, because an event fetched an hour ago but
finished yesterday is useless however fresh the fetch was. News is kept 3 days — a day-old
headline is still readable content.

#### Another credential leak, caught while verifying F7

`HttpLoggingInterceptor.Level.BASIC` (set during Phase C as the "safe" level) logs the full
request line — **including the query string**. Both aviationstack's `access_key` and
OpenWeatherMap's `appid` travel as query parameters, so debug builds would have written live
credentials to logcat on every call. Replaced with `RedactingLogInterceptor`, which logs
method/host/path and timing while replacing sensitive parameter values with `***`.

#### Real-time mode

WorkManager cannot poll faster than 15 minutes, so Bible §4's 1–5 minute cadence requires a
foreground service. It is opt-in and its ongoing notification states the battery cost plainly
rather than hiding it. **Flights are deliberately excluded from the fast loop** — the free
tier is 100 requests/month, so minute-level polling would exhaust it in under two hours;
`FlightPollingPolicy` continues to govern flights regardless of update mode. Registered with
`foregroundServiceType="dataSync"` and the Android 14+ permission.

#### Reordering is buttons, not drag-and-drop

Bible §5 says "drag-and-drop to reorder". The config sheet is opened by long-press on a
dashboard that is itself listening for horizontal swipes, and a drag handle would compete
with that gesture. Explicit up/down controls also work with TalkBack, which a custom drag
reorder does not without extra work. Deliberate divergence.

#### F6 — performance cannot be verified here

Bible §6 sets <100MB RAM, <2s cold start, 60fps and <5%/day battery. **None of these can be
measured without running on a device**, so none are claimed. Statically: the mascot drawables
add ~514KB, the APK is ~21.6MB (largely `material-icons-extended` and the six vintage fonts),
and the mascot is static at rest so it contributes no idle redraw. Real measurement belongs
in the Phase H test pass.

#### F7 — certificate pinning deliberately not implemented

Bible §12 asks for pinning on critical APIs. **Recommending against it here**, and flagging
rather than silently skipping: pins break when a provider rotates its certificate, and this
app has no remote kill switch or update channel to recover — a rotation would simply brick
weather, flights or Spotify until a new APK shipped. The providers rotate on their own
schedule with no notice to us. Given the data involved (public weather/news, the user's own
calendar) the risk pinning removes is much smaller than the outage risk it introduces.

What *is* in place: HTTPS enforced by default for every host, the single cleartext exception
scoped to `api.aviationstack.com` alone, all keys in `EncryptedSharedPreferences`, no
credential logging, and no `Log`/`println` calls anywhere in the codebase. **Open decision for
the user** — say the word and pinning goes in with a documented rotation procedure.

**Build state:** clean `assembleDebug` ✅ · `lintDebug` ✅ (was 9 errors from my own gating
edits; fixed by properly bracing the guards)

### ✅ Phase G — Tests, CI and docs (complete 2026-08-27)

Every item here was previously marked delivered in this file and did not exist.

| # | Task | Outcome |
|---|---|---|
| G1 | Unit tests | ✅ **46 tests, 0 failures** across 5 classes |
| G2 | Instrumented tests | ⏳ deferred — needs a device/emulator; see below |
| G3 | CI workflow | ✅ `.github/workflows/android-ci.yml` (the directory was empty) |
| G4 | README + SETUP_GUIDE | ✅ both written, scoped to verified claims only |
| G5 | Release signing + minification | ✅ signing config, R8 enabled, resource shrinking |

#### Test coverage

| Suite | Tests | Covers |
|---|---|---|
| `FlightPollingPolicyTest` | 15 | Window edges, terminal statuses, unknown schedules, and a full-lifecycle simulation asserting a flight costs <30 requests |
| `AviationStackMappingTest` | 9 | The real aviationstack payload shape, ISO-8601 colon offsets, actual-over-estimated, error bodies |
| `WeatherResponseTest` | 8 | Full and sparse payloads, seconds→millis conversion, icon URLs |
| `WidgetLayoutTest` | 8 | Toggle/reorder invariants, key round-trip |
| `CacheExpiryTest` | 6 | Per-cache cutoffs via fake DAOs |

**A test immediately caught a real bug.** `WeatherResponse.tempMin`/`tempMax` were non-null
with a `0.0` default, so `main?.tempMax ?: main?.temp` could never fall back — any payload
without `temp_min`/`temp_max` would have displayed a high/low of **0°**. Fields are now
nullable so absence is distinguishable from a genuine zero.

G2 is deferred rather than faked: instrumented tests need a device or emulator, and writing
them without ever running them would repeat exactly the mistake this log documents.

#### Release build

R8 and resource shrinking are on. Required rules were added for Gson field reflection
(without which DTOs parse to nulls **in release builds only** — a classic ship-breaker), for
Retrofit interfaces, and for the manifest-resolved widget provider, foreground service and
OAuth activity. Tink's optional `KeysDownloader` references Google HTTP client and Joda-Time
that this app never calls; suppressed rather than shipping two unused libraries.

| Build | Size |
|---|---|
| Debug | 21.6 MB |
| Release (minified + shrunk) | **4.3 MB** |

Signing reads a gitignored `keystore.properties` (template committed as
`keystore.properties.example`). Without it `assembleRelease` still succeeds and simply
produces an unsigned APK, so CI never breaks on a missing credential.

**Build state:** clean `testDebugUnitTest` ✅ 46/46 · `lintDebug` ✅ · `assembleDebug` ✅ ·
`assembleRelease` ✅

### ✅ Phase H — Build and handoff (complete 2026-08-27)

Final verification run clean from `clean`: 46/46 tests, lint clean, both APKs produced and
the debug APK signature verified. Every component we declare was confirmed present in the
built APK, not just in source.

#### Three unused permissions removed

Auditing the shipped manifest against actual code found three permissions declared but never
exercised — Bible §12 asks for the minimum necessary:

| Removed | Why it was unnecessary |
|---|---|
| `ACCESS_FINE_LOCATION` | **Device location is never read.** The user types a place name in Settings and it is resolved with `Geocoder`, which needs no permission |
| `ACCESS_COARSE_LOCATION` | Same |
| `WRITE_CALENDAR` | `CalendarRepository` only ever reads |

This matters beyond tidiness: an unused location permission shows users a prompt for a
capability the app does not have, and would require a Play Store data-safety declaration for
data never collected. Both are documented in the manifest as re-addable if GPS-based weather
is ever implemented. **12 permissions → 9.**

#### Handoff

[TESTING.md](TESTING.md) is a 15-step, ~90-check device script ordered by dependency —
navigation first, then keys, then each widget, then appearance, accessibility, performance
and robustness. It ends with a "known not implemented" list so gaps already recorded here
are not re-filed as bugs.

Step 14 carries the Bible §6 performance targets with `adb` commands to measure them, since
those are the only claims that still cannot be made from this machine.

---

## Repairs Applied (2026-08-26)

### Resource / build-config blockers (8)
1. **`gradle.properties` did not exist** → created; `android.useAndroidX=true` was the hard stop.
2. `time_weather_widget_info.xml` sat in `app/src/main/xml/` → moved to `app/src/main/res/xml/`.
3. `res/font/about.md` — a Markdown file in a resource folder → removed.
4. All 13 font files were CamelCase (invalid resource names) → renamed to lowercase snake_case.
5. `<font-family>` blocks lived in `res/values/font_certs.xml` → moved to three `res/font/*.xml` files.
6. **No launcher icon existed** (manifest referenced a nonexistent `@mipmap/ic_launcher`) → adaptive icon + pre-API-26 fallback authored.
7. Unescaped `&` in `strings.xml` → escaped.
8. `local.properties` created and added to `.gitignore`.

### Kotlin compile errors (137 → 0)
- **Missing imports / wrong qualifiers**: `CacheLevel`, `MascotStateEntity`, `asStateFlow`, `org.w3c.dom.Element`, and the `Icons.Default.*` filled extension properties across 6 files.
- **Missing dependency**: added `androidx.compose.material:material-icons-extended`.
- **`CacheManager` used as if static**: added a stateless top-level `cacheLevelFor(timestamp, maxAgeMs)` helper and repointed ~10 call sites.
- **Data-class field drift**: `MascotStateEntity` uses `animation`/`lastUpdate` (call sites said `lastUpdated`); `NewsArticle` uses `pubDate` (call sites said `publishedAt`).
- **Component signature drift**: `WidgetStateHandler` call sites used `isError`/`loadingMessage`; reconciled and added `loadingMessage` passthrough.
- **`WeatherResponse` DTO did not exist** → written (`data/remote/WeatherResponse.kt`) with `toDomainModel()`; `WeatherEntity` gained `humidity`/`windSpeed` (schema v2 → v3, destructive migration — all tables are API caches).
- **Missing repository methods**: `MascotRepository.updateMascotState()` added; wrong call names corrected (`getRssFeedUrls`→`getRssFeeds`, `getCurrentTrack`→`fetchAndCachePlayback`, `getMascotState`→`getCachedMascotState`).
- **Real API misuse**: `NotificationManagerCompat.notify/cancel` called statically; `NotificationCompat.CATEGORY_WEATHER`/`CATEGORY_NEWS` do not exist; `Converter.Factory.responseBodyConverter` takes `Type` not `Class<*>`; a broken hand-rolled `ViewModel.async` extension; `PreferencesManager` accessors treated as `Flow`s.
- **`UpdateScheduler`** enqueued a `PeriodicWorkRequest` through `enqueueUniqueWork` → split to `enqueueUniquePeriodicWork` for ambient/realtime.

### Runtime correctness fixes
- **Swipe navigation never worked**: `detectHorizontalDragGestures` was called without `onHorizontalDrag`, so mode switching — the app's headline interaction — was inert. Implemented with drag accumulation and a commit-on-release threshold.
- **Background sync would have failed on every run**: `DashboardUpdateWorker` is a `@HiltWorker`, but the app never supplied a `HiltWorkerFactory`. `QuantumSlateApplication` now implements `Configuration.Provider`, and the manifest removes WorkManager's default startup initializer (it was set to `merge`, which is wrong for a custom factory).
- **Hilt `MissingBinding`**: `CacheManager`, `PreferencesManager`, and `WeatherRepository` requested a bare `Context`; qualified with `@ApplicationContext`.
- **Notifications**: all posts now route through a permission-guarded helper (Android 13+ `POST_NOTIFICATIONS`), fixing a lint error and a potential `SecurityException`.
- `.gitignore` had stray markdown ``` fences from a paste → removed.

---

## Next Steps

### Immediate
1. **Install and run on a device/emulator** — nothing here has been exercised at runtime yet.
2. Enter API keys in Settings (OpenWeatherMap, flight API), grant Notification access for Now Playing, and confirm each widget fetches.
3. Verify swipe navigation across all three modes.
4. Confirm WorkManager sync actually runs now that the Hilt factory is wired.

### Known gaps to close
5. Bind `TimeWeatherWidget` to `WeatherRepository` (currently placeholder data).
6. Write the test suite (`src/test`) — none exists.
7. Add the CI workflow — none exists.
8. Write README.md / SETUP_GUIDE.md.
9. Add a release signing config (`assembleRelease` currently produces an unsigned APK; `minifyEnabled` is false).
10. **Calendar widget has no data source.** Entity, DAO, domain model and UI all exist, but
    there is no `CalendarRepository`, no `CalendarContract` query, and no Google Sign-In —
    nothing ever populates the table, so the widget will always render empty.

---

*Status reflects a verified build, not a verified product.*
