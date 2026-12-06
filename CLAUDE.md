# CLAUDE.md — working rules for QuantumSlate

Android tablet dashboard. Single Gradle module, Kotlin, Compose, MVVM, Hilt, Room.
~24k lines of Kotlin across 125 source files. **JDK 17 only** — Gradle 8.2 / AGP 8.2
reject newer JDKs, and the failure message does not say so.

---

## Read in this order. Stop as soon as you have the answer.

| Question | Where | Cost |
|---|---|---|
| Where does X live? What declares Y? | **[docs/CODEMAP.md](docs/CODEMAP.md)** — grep it | ~5k tokens, one file |
| How do the pieces fit? What is the rule here? | [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) | ~1.5k |
| Was this already tried? Why is it like this? | [docs/PROGRESS.md](docs/PROGRESS.md) — **search, do not read through** | big; grep it |
| What is left to do? | [ROADMAP.md](ROADMAP.md) (a phase log, not a description) | medium |
| How do I test on the device? | [TESTING.md](TESTING.md) | medium |
| What did the brief ask for? | [docs/QuantumSlateBible_1.0.md](docs/QuantumSlateBible_1.0.md) | medium |

**Do not open source files to find out where something is.** CODEMAP.md lists every
top-level public declaration in the project, by file, with line counts. Grep it first:

```powershell
Select-String -Path docs/CODEMAP.md -Pattern 'Flight'
```

Then open the one or two files it names. Reading the tree to orient yourself costs tens
of thousands of tokens and is never necessary here.

`docs/archive/` is superseded by definition. Read it only to answer "why was this done",
never "how does this work".

---

## Guardrails — these exist because each one has already gone wrong here

**1. The code is the source of truth. Docs are a cache, and caches go stale.**
Where a document and the code disagree, the code wins, and the document is a bug — fix
it in the same change. On 2026-12-06 the README still claimed four dashboard modes
months after the pivot to three.

**2. Three shipping modes: Quantum Daily, QuantumEffect, Cosmic.**
`PreferencesManager.UiMode.shipping` is the authority. `MINIMALIST` and `DATA_DENSE` were
retired in August and deleted on 2026-12-06, enum values included; a preference still
holding one of those names falls back to `UiMode.default`. If you are about to state a
number of modes, pages or widgets, read the enum.

**3. Never state a test count, a file count or a "passes lint" from memory.**
Counts live in CODEMAP.md, which is generated. Run the thing or cite the generated file.
"212 unit tests pass" is only true of the moment someone ran them.

**4. Say what you verified and how.** "Builds" means `assembleDebug` returned 0 in this
session. "Works on the device" means someone sideloaded the APK and looked. These are
different claims and this project has been burned by blurring them — docs/PROGRESS.md
ends sections with *"Status reflects a verified build, not a verified product."* for that
reason. An emulator cannot verify notification-listener access, the screen saver on real
docking, or ComfyUI over the LAN.

**5. The device is the user's job.** They sideload the debug APK themselves. Build it,
tell them the path, and give them the TESTING.md rows that cover the change. Do not claim
device behaviour you have not been told about.

**6. Regenerate the codemap when declarations move.**

```powershell
powershell -NoProfile -File tools/gen-codemap.ps1
```

`-Check` exits 1 if `docs/CODEMAP.md` is stale, for CI. If you add a directory, add a
line for it in `tools/codemap-areas.txt` — the generator flags undescribed areas.

**7. Secrets.** Keys live in `EncryptedSharedPreferences` only. Never a default, never a
log line, never a test fixture, never a commit. `local.properties` and
`keystore.properties` are gitignored and stay that way.

---

## Conventions

- **Add a widget once**, in `ui/components`, and present it through `ui/lens`. A
  `when (mode)` branch inside a widget is the thing that layer exists to delete. All three
  themes go through the lens as of 2026-12-06 — none reads `uiState` to decide loading,
  empty, failed or permission-blocked for itself.
- **A mode's wording belongs in `ModeVocabulary`**, not in a widget body. "NO VESSELS
  TRACKED" lived in the QuantumEffect flight panel until it became a vocabulary entry; a
  test now fails if such a string drifts back.
- **DTOs never leave `data/`.** Map to `domain/model` at the repository boundary.
- **Every Hilt binding lives in `di/`.** One module per concern.
- **A missing key or an unreachable service downgrades the output, never blanks the
  widget.** Chains (`data/insight`, `data/illustration`) degrade and report which tier
  ran and why the others were skipped. The terminal tier must stay last in its enum and
  allowed by every policy — `OfflineGuaranteeTest` pins both, and breaking either turns a
  graceful degrade into a crash.
- **Room migrations are destructive on purpose** — every table is an API cache.
- `data/astro` is pure: no I/O, no Android types. Keep it that way; that is why it is
  cheap to test.
- Retired code stays only while it compiles for free. When it costs a fix, delete it. Check for
  call sites across **all** of `app/src` and for `@Preview` before calling anything dead, and
  watch for a name declared twice in one package — two of those hid a dead widget generation
  until 2026-12-06.
- **Nothing ticks while nothing is on screen.** A stopped Activity keeps its composition, so a
  `LaunchedEffect` with a `delay` runs on a docked tablet nobody is looking at. Display tickers
  use `rememberNow`; a loop that reaches a repository wraps `repeatOnLifecycle` itself.
- A widget's non-content states, and the motion between them, belong to `WidgetFrame`. It
  animates on a change of *state*, never on new data — `WidgetPresentation.stateKey`, and three
  tests that say so.

## Commands

```powershell
./gradlew assembleDebug                   # APK -> app/build/outputs/apk/debug/
./gradlew testDebugUnitTest lintDebug     # everything checkable without a device
./gradlew connectedDebugAndroidTest       # needs a device or emulator
./gradlew assembleDebug -PcomposeMetrics=true   # -> app/build/compose-reports
powershell -NoProfile -File tools/gen-codemap.ps1
```

`-PcomposeMetrics=true` writes which composables are skippable and why each class is stable.
Use it instead of reasoning about recomposition: on 2026-12-06 the claim "29 fields is the
problem" was wrong and the report said what the problem actually was.

A Gradle build here takes minutes — run it in the background rather than blocking.

## Commits

Themed and scoped: one concern per commit, a subject line that says what changed and a
body that says why. The nine commits of 2026-12-06 are the pattern.
