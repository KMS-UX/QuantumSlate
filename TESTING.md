# QuantumSlate — Device Test Script

**Last reconciled against the code: 2026-12-06.** Three shipping modes
(Quantum Daily → QuantumEffect → Cosmic), three pages each. If a row here disagrees with
the app, the app is right — fix the row.

Work top to bottom. **Order matters**: nothing data-driven can pass until the keys in
Step 2 are entered. Weather, calendar, news, now-playing, sky, device vitals and photos
need no key at all.

Mark each row **PASS** / **FAIL** / **N/A** and note anything unexpected. A `FAIL` with the
step number is far more actionable than "almost nothing worked".

```bash
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

If the app misbehaves, capture logs alongside the failing step:

```bash
adb logcat -s QuantumSlateHttp:D AndroidRuntime:E
```

---

## Step 1 — Launch and navigation

*No keys needed. If any of these fail, stop and report — later steps depend on them.*

| # | Action | Expected | Result |
|---|---|---|---|
| 1.1 | Launch from the app drawer | Opens without crashing; launcher icon is the blue slate | |
| 1.2 | Look at the screen | Time and date shown, updating live | |
| 1.3 | Look at the bottom | **Three** dots, first one highlighted | |
| 1.4 | Swipe left | Moves to QuantumEffect; second dot highlights | |
| 1.5 | Swipe left once more | Cosmic | |
| 1.6 | Swipe left again at the last mode | Nothing happens (no wrap-around) | |
| 1.7 | Swipe right back to the first | Returns through the modes in reverse | |
| 1.8 | Tap the 3rd dot directly | Jumps straight to Cosmic | |
| 1.9 | Look top-right of each mode | A **gear icon** on all three | |
| 1.12 | Swipe **vertically** in each mode | Three pages per mode; page titles match the mode | |
| 1.10 | Tap the gear | Settings opens | |
| 1.11 | Press system Back | Returns to the **same mode** you left | |

## Step 2 — Settings and keys

| # | Action | Expected | Result |
|---|---|---|---|
| 2.1 | Scroll Settings | Cards: Sources, weather, calendar, flights, news, Photo frame, now-playing, Cosmic insight, Galactic Wire pictures, Appearance, Display, Updates, About. Card wording changes per theme | |
| 2.2 | Weather | **No key needed** — Open-Meteo. Confirm there is no key field | |
| 2.3 | Enter your AeroDataBox (or aviationstack) key, save | Retains the value | |
| 2.4 | Set **Location** to a city name (e.g. `Edinburgh`) | Retains the value | |
| 2.5 | Back to dashboard | Weather widget populates **without a manual refresh** | |
| 2.6 | Force-stop the app, relaunch, open Settings | Keys still there | |

> Each source card reports what it last did and why a tier was skipped. If something is
> empty, read that line before filing a bug.

## Step 3 — Weather

| # | Action | Expected | Result |
|---|---|---|---|
| 3.1 | Quantum Daily → Weather & Almanac | Temperature, conditions and air quality for your city | |
| 3.2 | Pull down from the top | Refresh spinner appears, then data refreshes | |
| 3.3 | Enable airplane mode, pull to refresh | Cached data stays visible with a staleness indicator — **not** a blank widget | |
| 3.4 | Disable airplane mode, refresh | Recovers | |

## Step 4 — Calendar

| # | Action | Expected | Result |
|---|---|---|---|
| 4.1 | Quantum Daily → Front Page | Calendar shows **Grant access** | |
| 4.2 | Tap it | System permission dialog | |
| 4.3 | Allow | Widget populates with upcoming events | |
| 4.4 | Check the events | Colour stripe matches the source calendar; times correct | |
| 4.5 | Check labels | Today's events say "Today", tomorrow's say "Tomorrow" | |
| 4.6 | Deny instead (fresh install) | Shows the grant prompt again, not a crash or silent blank | |

## Step 5 — News

| # | Action | Expected | Result |
|---|---|---|---|
| 5.1 | Quantum Daily → Reading Room, find News | Shows an empty state with a **+** | |
| 5.2 | Tap **+**, enter `http://example.com/feed` | Rejected: "Feed must use https://" | |
| 5.3 | Enter `https://feeds.bbci.co.uk/news/rss.xml` | Accepted | |
| 5.4 | Wait for refresh | Headlines appear | |
| 5.5 | Tap **+** again, re-enter the same URL | Rejected as duplicate | |

## Step 6 — Flights *(spends your monthly quota — 100 on aviationstack, ~200 on AeroDataBox)*

| # | Action | Expected | Result |
|---|---|---|---|
| 6.1 | Find the Flights widget | Empty state with a **+** | |
| 6.2 | Tap **+**, enter `XX` | Rejected: format hint shown | |
| 6.3 | Enter a real flight number departing today, e.g. `BA2490` | Accepted | |
| 6.4 | Wait for refresh | Flight row with route and status | |
| 6.5 | QuantumEffect mode, TRANSIT panel | **API BUDGET** meter showing remaining requests | |
| 6.6 | Add a third flight | Only the two most recent are tracked | |

## Step 7 — Now Playing

*No OAuth, no client ID, no registered app. Reads whatever media session is active, so any
player works — Spotify, a podcast app, a radio stream.*

| # | Action | Expected | Result |
|---|---|---|---|
| 7.1 | Settings → the now-playing card | Asks for **notification listener access** | |
| 7.2 | Grant it in the system dialog | Card reports access granted | |
| 7.3 | Play something in any app | Track, artist and artwork appear | |
| 7.4 | Use the transport controls | Pause / next act on the playing app | |
| 7.5 | Play from a *different* app | Switches to that session | |
| 7.6 | Stop playback | Degrades to an idle state, not a blank panel | |

## Step 8 — Mascot (Quantum Boy)

| # | Action | Expected | Result |
|---|---|---|---|
| 8.1 | Each of the three modes | Quantum Boy visible in all three | |
| 8.2 | Look closely | Clean edges — no cream halo or missing limbs | |
| 8.3 | Watch for ~30 seconds | **Static** unless the mood changes — he should not loop constantly | |
| 8.4 | Settings → Appearance → disable mascot animation | Becomes fully static | |
| 8.5 | Settings → Appearance | Reads "Quantum Boy"; no dead character picker | |

## Step 9 — Appearance

| # | Action | Expected | Result |
|---|---|---|---|
| 9.1 | Quantum Daily masthead | Serif masthead — **not** the system default font | |
| 9.2 | Retro folio line | `VOL. I` / date / `PRICE 5¢` between rules | |
| 9.3 | QuantumEffect mode | Near-black background, teal/gold accents, scanlines, corner ticks on panels | |
| 9.4 | Settings → Appearance → Dark | Quantum Daily switches to dark | |
| 9.5 | Settings → Appearance → Light | It switches back | |
| 9.6 | QuantumEffect and Cosmic under both | Stay dark either way (by design) | |
| 9.7 | Settings → default theme → Cosmic; force-stop; relaunch | Opens **in Cosmic** | |

## Step 10 — Widget configuration

| # | Action | Expected | Result |
|---|---|---|---|
| 10.1 | **Long-press** anywhere on a dashboard | Config sheet slides up | |
| 10.2 | Toggle News off | Disappears from the dashboard | |
| 10.3 | Move a widget up | Order changes in the list | |
| 10.4 | Force-stop, relaunch, long-press | Your changes persisted | |
| 10.5 | Toggle News back on | Returns **to its previous position**, not the end | |

## Step 11 — Home screen widget

| # | Action | Expected | Result |
|---|---|---|---|
| 11.1 | Add "Time & Weather" from the widget picker | Places on the home screen | |
| 11.2 | Read it | Time, date, and a **real temperature** — not `--°` | |
| 11.3 | Compare to the app | Same temperature | |
| 11.4 | Tap the refresh button | Redraws | |
| 11.5 | Tap the body | Opens the app | |

## Step 12 — Update modes and battery

| # | Action | Expected | Result |
|---|---|---|---|
| 12.1 | Settings → Updates → Real-time | Ongoing notification appears | |
| 12.2 | Read the notification | States it uses **noticeably more battery** | |
| 12.3 | Switch to Ambient | Notification disappears | |
| 12.4 | Leave on Real-time 30 min, check flight budget in QuantumEffect | Budget **unchanged** — flights are excluded from the fast loop | |

## Step 13 — Accessibility *(Bible §13)*

| # | Action | Expected | Result |
|---|---|---|---|
| 13.1 | Enable TalkBack, swipe through a dashboard | Every icon announces a meaningful label | |
| 13.2 | Focus the mascot | Announces mood, e.g. "Mascot is waving, everything looks good" | |
| 13.3 | Focus the mode dots | Announces the mode and its position out of **three** | |
| 13.4 | Android Settings → Display → Font size → largest | Text scales; nothing clipped or overlapping | |

## Step 14 — Performance *(the Bible §6 targets, unmeasured so far)*

Run with the app open, then record actuals:

```bash
adb shell dumpsys meminfo com.quantumslate.dashboard | grep TOTAL
adb shell am start -W -n com.quantumslate.dashboard/.MainActivity | grep TotalTime
adb shell dumpsys gfxinfo com.quantumslate.dashboard | grep -A3 "Janky frames"
```

| # | Target | Measured | Result |
|---|---|---|---|
| 14.1 | RAM < 100 MB | | |
| 14.2 | Cold start < 2 s | | |
| 14.3 | Janky frames low (60 fps) | | |
| 14.4 | Battery < 5%/day in Daily mode (leave overnight) | | |

## Step 15 — Robustness

| # | Action | Expected | Result |
|---|---|---|---|
| 15.1 | Rotate the device in each mode | No crash; stays on the same mode and page; two columns in landscape | |
| 15.2 | Background 10 min, return | State intact | |
| 15.3 | Airplane mode, cold launch | Opens with cached data; no crash | |
| 15.4 | Clear app data, relaunch | Starts clean at Quantum Daily, prompts for keys again | |

---

## Reporting

For each failure, note: **step number**, what happened, and whether it's reproducible.

Known-not-implemented — please don't file these as bugs:

- Mascot accessories (umbrella in rain, sunglasses in sun) — base art has no accessory layers
- Only one mascot character — the spec asks for four
- Certificate pinning — deliberately omitted; see docs/PROGRESS.md
- Drag-and-drop widget reorder — up/down buttons instead, so it doesn't fight the swipe
- Minimalist and Data-Dense modes — retired 2026-08-28; the code is unreferenced

---

## Step 16 — Round 2 features

*Added after the 2026-09-14 device round. Items 16.6–16.9 are the ones that round could
**not** cover; they are the reason this section exists.*

| # | Action | Expected | Result |
|---|---|---|---|
| 16.1 | Leave the screen untouched for the idle interval | Pages take turns on their own (burn-in protection) | |
| 16.2 | Settings → Display → time-of-day themes, then wait past sunrise/noon/sunset while idle | Theme changes on its own; swiping keeps your choice until the next change | |
| 16.3 | Set the dim hours to now | Dashboard dims; tapping brightens it for two minutes | |
| 16.4 | Enable the night face, enter the dim hours | Dim clock and next alarm on black | |
| 16.5 | Dock or charge the tablet with QuantumSlate set as screen saver | Dashboard (or the photo slideshow, if enabled) runs as the screen saver | |
| 16.6 | **AeroDataBox:** paste a key in the flights card, track a flight | Gates, terminals and revised times | |
| 16.7 | **Model-written text:** with a Gemini key or a local model, open Morning Edition and Galactic Wire | Says "Gemini" or "local model" instead of "offline" | |
| 16.8 | **ComfyUI from the tablet:** start ComfyUI on the PC with `--listen`, enter `http://<PC address>:8188` in the Wire pictures card, press **Draw today's picture again** | Status line names the tier that drew it and why others were skipped | |
| 16.9 | **Local model over plain HTTP** | Reaches it; the cleartext guard allows private ranges only | |
| 16.10 | Device vitals panel | Battery, charging state and next alarm match the system | |
| 16.11 | Cosmic → Sky | Zodiac wheel, moon phase and aspects render; no network needed | |
| 16.12 | Photo frame, after granting photo access | Shows your photos, not a placeholder | |

---

## Step 17 — Widget states after the lens refactor (2026-12-06)

*Quantum Daily and QuantumEffect now render every widget through the shared lens. The
**content** of each widget should look exactly as it did; the **empty, loading, failed and
permission-blocked** states deliberately look different — they are the shared state
widgets, styled by each mode's theme, instead of a bespoke line of text per widget. Walk
both modes, not just one.*

| # | Action | Expected | Result |
|---|---|---|---|
| 17.1 | With keys and permissions in place, compare each page of Quantum Daily to a screenshot from before | Content identical: same fields, same order, same type | |
| 17.2 | Same for QuantumEffect | Content identical; panel headings and corner ticks unchanged | |
| 17.3 | Revoke calendar permission, open both modes | Calendar shows a **grant** action, not "no events" and not a crash | |
| 17.4 | Cold launch with no cache, watch the weather widget | A loading state first, **not** "Forecast unavailable" / "NO SIGNAL" | |
| 17.5 | Airplane mode with a warm cache, pull to refresh | Readings stay, plus "Showing last known values" | |
| 17.6 | Airplane mode with no cache | A failure state with a **retry** that works once back online | |
| 17.7 | Remove all RSS feeds | Quantum Daily: "No feeds yet." QuantumEffect: "NO INCOMING TRANSMISSIONS" | |
| 17.8 | Track no flights | Quantum Daily: "No flights tracked." QuantumEffect: "NO VESSELS TRACKED" | |
| 17.9 | QuantumEffect → Operations with no flights | The **API Budget** meter is still shown — it sits outside the widget frame on purpose | |
| 17.10 | Track two flights in Quantum Daily | Rows read "Departs HH:MM, arrives HH:MM"; QuantumEffect reads DEPART / ARRIVE | |
| 17.11 | Quantum Daily → Weather & Almanac | Sunrise and sunset still appear in the almanac paragraph | |
| 17.12 | QuantumEffect → Operations | The **Cloud cover** stat bar still has a value | |

---

## Step 18 — Offline and no keys (Phase O)

*The requirement the whole insight and illustration layering exists to satisfy: quality
degrades, availability never does. Two different states, and they fail differently.*

**What is already automated, so you need not re-check it by hand:** the chain invariants
(`OfflineGuaranteeTest`, 9 unit tests) and a keyless render of all three modes
(`OfflineDashboardTest`, instrumented — **never yet executed**, so its first run belongs
here). Run them with:

```bash
./gradlew testDebugUnitTest --tests "*OfflineGuaranteeTest*"
./gradlew connectedDebugAndroidTest --tests "*OfflineDashboardTest*"
```

### 18a — Nothing configured

*Clear app data first, or clear every key in Settings. The model tiers should report "not
configured" and skip **instantly** — no spinner, no timeout.*

| # | Action | Expected | Result |
|---|---|---|---|
| 18.1 | Launch and walk all 9 pages (3 modes × 3) | Every page renders; nothing blank, nothing crashed | |
| 18.2 | Quantum Daily → Front Page masthead | "set by **offline** press" | |
| 18.3 | QuantumEffect → Overview briefing | "SOURCE · **OFFLINE**" | |
| 18.4 | Cosmic → Sky | Zodiac wheel, moon phase and aspects all render — these are computed, never fetched | |
| 18.5 | QuantumEffect → Comms & Audio, Galactic Wire | Stories shown, tagged "**OFFLINE**"; picture tagged "ART · **ON-DEVICE**" | |
| 18.6 | Time how long the edition takes to appear | Effectively immediate. A pause here means a tier is being contacted without a key | |
| 18.7 | Settings → Cosmic insight | Reports why each model tier was skipped — "not configured", not a blank line | |
| 18.8 | Settings → each source card | Weather ready (no key needed); flights need attention; news not set up | |

### 18b — Keys saved, airplane mode

*This is the case no test covers: the providers do attempt a call and report **no network**,
which is a different reason and a different timing path from 18a.*

| # | Action | Expected | Result |
|---|---|---|---|
| 18.9 | With a Gemini key saved, enable airplane mode, request a fresh edition | Still produces an edition, badged **offline** | |
| 18.10 | How long did it take? | It should give up quickly, not hang on a TCP timeout | |
| 18.11 | Settings → Cosmic insight after that attempt | Says **no network**, not "not configured" — the two must stay distinguishable | |
| 18.12 | Galactic Wire picture in airplane mode | Falls through ComfyUI and Gemini to the on-device collage; the status line names both skips | |
| 18.13 | Weather, news, flights widgets with a warm cache | Cached readings plus "Showing last known values" | |
| 18.14 | Weather, news, flights with **no** cache | A failure state with a retry, not a blank panel | |
| 18.15 | Leave airplane mode | Everything recovers without a restart | |
| 18.16 | Settings → Cosmic insight → **No AI**, then leave airplane mode | Still offline-badged; no model is contacted even though a key and a network exist | |

---

## Step 19 — The December polish pass (2026-12-06)

*Everything below was written and verified on the JVM in one sitting and has never been on a
tablet. Together with steps 17 and 18 this is the single device pass they are all waiting on:
do 17, 18 and 19 in one go, because they overlap and a failure in one will look like a failure
in another.*

**Already automated, so do not re-check by hand:** the ticker arithmetic (`TickerTest`, 5
tests), the no-blink animation key (3 tests in `WidgetPresenterTest`), the policy
correspondence (`OfflineGuaranteeTest`). Compose skippability is measured, not eyeballed:

```bash
./gradlew assembleDebug -PcomposeMetrics=true     # app/build/compose-reports
```

### 19a — Nothing ticks while nobody is looking

*Six loops used to run on a stopped dashboard, two of them fetching from repositories. The
point of these rows is that they stopped **and that they start again** - a ticker that pauses
and never resumes looks identical to a working one until you come back to it.*

| # | Action | Expected | Result |
|---|---|---|---|
| 19.1 | Dashboard open, watch the clock for a minute | The minute changes when the minute changes, not up to a second late |  |
| 19.2 | Press home, wait 5 minutes, return | Clock is correct immediately, not 5 minutes behind |  |
| 19.3 | Press home, wait 5 minutes, return to Quantum Daily → Front Page | Morning Edition is there; it should not re-fetch visibly or flash |  |
| 19.4 | Let the screen saver take over, watch its clock | **Still ticking.** The dream is its own lifecycle owner; if this froze, the pausing was applied too broadly |  |
| 19.5 | Leave the dream, return to the dashboard | Everything resumes; nothing stuck at the time it stopped |  |
| 19.6 | Battery and next-alarm lines after returning from 5 minutes away | Current, not stale |  |
| 19.7 | Mascot with animations on, press home and return | Dancing/posing resumes; it was paused, not broken |  |
| 19.8 | Overnight if you can: note battery at bedtime and at breakfast | Lower drain than before this pass. This is the whole point and the only honest way to see it |  |

### 19b — The fade between widget states

*A fade on a real state change, and no fade when data merely arrives. The second half is the
one that matters on a dashboard you look at for hours.*

| # | Action | Expected | Result |
|---|---|---|---|
| 19.9 | Cold start with a warm cache, watch a weather panel through a refresh | Values update in place. **No fade, no flash** |  |
| 19.10 | Turn off wifi with no cache, watch a panel go to its failure state | A gentle crossfade, about a fifth of a second |  |
| 19.11 | Restore wifi and let it load | Fades back to content; the panel does not jump in size as it fades |  |
| 19.12 | Revoke calendar permission, open Quantum Daily → Front Page | Fades to the permission prompt, not to "no events" |  |
| 19.13 | Watch a panel that is stale (cached data, failed refresh) | Shows values with "Showing last known values" and does **not** fade on each retry |  |
| 19.14 | All of 19.9-19.13 again in QuantumEffect and Cosmic | Identical behaviour, each in its own palette - it is one piece of code |  |

### 19c — TalkBack

*18 clickable things had no role at all, so nothing announced itself as anything.*

| # | Action | Expected | Result |
|---|---|---|---|
| 19.15 | TalkBack on, swipe through Quantum Daily → Front Page | Headlines announce as buttons, with "double tap to read this article" |  |
| 19.16 | Reach the page dots at the bottom | Announced as **tabs**, with "Page 2 of 3: Weather & Almanac" |  |
| 19.17 | Reach the mode dots | Announced as tabs, naming the mode |  |
| 19.18 | Reach the now-playing row | Announces as a button, "open the app that is playing" |  |
| 19.19 | Settings → any switch row | Announced as a **switch**, with its on/off state - not as a button |  |
| 19.20 | Settings → a value row that opens a dialog | Announced as a button |  |
| 19.21 | Photo frame page | The photo is announced, not skipped silently |  |
| 19.22 | The mascot | Announced **once**, with its mood - not twice |  |

### 19d — Nothing fell off in the refactors

*Three deletions and a four-way file split. These rows exist because a successful compile says
nothing about whether a card still appears.*

| # | Action | Expected | Result |
|---|---|---|---|
| 19.23 | Settings, scroll the whole screen top to bottom | Every card is present: all eight sources, then appearance, display, updates, about |  |
| 19.24 | Settings → tap a row in the status summary | Scrolls to that source's card, as before |  |
| 19.25 | Settings → set and clear a key | Reports "set" without ever showing the value |  |
| 19.26 | Every row in Settings | Still comfortably tappable - they are all 48dp, but confirm by thumb |  |
| 19.27 | All three modes, every page | No panel missing and no duplicate. 1,203 lines of superseded widgets were deleted; this is the row that would catch one of them having still been in use |  |
| 19.28 | Quantum Daily → Weather & Almanac → sunrise and sunset | Present and correct - they reach the newspaper through the lens |  |
| 19.29 | Appearance card | Offers the three modes and **no** light/dark switch. The dark-mode preference was dead plumbing and is gone |  |

### 19e — The home screen widget

*The only thing in this pass with a user-visible change by design.*

| # | Action | Expected | Result |
|---|---|---|---|
| 19.30 | Long-press home → widget picker → find QuantumSlate | Now shows a description: "Displays current time and weather conditions" |  |
| 19.31 | Place the widget, before its first update | Blank fields, **not** "12:00" and "Mon, Jan 1" - those were shipped placeholders and are now tools-only |  |
| 19.32 | Wait for the first update | Real time, date and temperature |  |
| 19.33 | Tap the refresh button with a thumb | Hits first time. It grew from 24dp to 40dp; the icon should look unchanged |  |
| 19.34 | TalkBack on the widget | Refresh announces "Refresh widget data"; the weather icon announces its conditions |  |
