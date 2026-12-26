# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## What this is

A single-module Android app (Kotlin, Jetpack Compose, Material 3, minSdk 33) with four tabs:
upcoming launches, space news, launch history, and settings. The iOS port lives in a separate
repository, not here.

## Commands

Gradle needs a JDK 17+; from a shell outside Android Studio, use its bundled one:

```bash
export JAVA_HOME="/Applications/Android Studio.app/Contents/jbr/Contents/Home"

./gradlew assembleDebug                      # debug APK
./gradlew testDebugUnitTest                  # JVM unit tests (includes the Robolectric screenshot tests)
./gradlew testDebugUnitTest --tests 'com.example.spacenewslaunchertracker.LaunchHistoryTest'
./gradlew testDebugUnitTest --tests '*TimelineMathTest.zooming*'   # one test (names are backticked sentences)
./gradlew connectedDebugAndroidTest          # instrumented tests on a running emulator/device
./gradlew verifyRoborazziDebug               # unit tests + compare screenshots with references (what CI runs)
./gradlew recordRoborazziDebug               # rewrite reference screenshots after an intended UI change
```

On-device UI tests (AndroidViewClient + CulebraTester2, against a running emulator) live in
`uitests/` with their own mise-managed venv and runner; CI does not run them. See
`uitests/README.md`:

```bash
cd uitests && mise run test        # or test:functional, test:screenshots, record, install
```

There is no project lint configuration; AGP's default `./gradlew lintDebug` works but CI does not run it. CI (`.github/workflows/build.yml`) runs
`verifyRoborazziDebug assembleDebug` on pushes to `main` and on PRs, uploads the debug APK
as `app-debug`, and uploads `screenshot-diffs` only when a screenshot differs.

## Architecture

**State flows one way.** `ui/AppViewModel` owns every `StateFlow` (launches, news, history,
display and Bedrock settings, per-launch explanations) and constructs the repositories.
`MainActivity` collects them and passes plain state plus callbacks into the tab composables
(`ui/LaunchesTab`, `ui/NewsTab`, `ui/history/HistoryTab`, `ui/SettingsTab`). The only ticking
clock is in `MainActivity` (`SpaceTrackerApp`); it is passed down as a `() -> Instant` lambda so
only the clock-reading composables recompose each second.

**Data sources and caching** (`data/`):
- `SpaceRepository` — Launch Library 2 (upcoming launches) and Spaceflight News API. LL2 allows
  only ~15 anonymous requests/hour, so caching is two-layered: an in-memory entry per endpoint
  plus an OkHttp disk cache with a forced 15-minute `max-age`. It always fetches 30 items and
  slices, so slider changes never hit the network.
- `HistoryRepository` — every orbital launch since 1957 from GCAT (`derived/launchlog.tsv`,
  ~5 MB, one row per object), parsed by `GcatParser` into `LaunchHistory`. Fetched only when the
  History tab first opens, cached for a day, revalidated by ETag. LL2 was rejected for history
  because paging 7,500 launches would take ~75 requests.
- `LaunchHistory` answers "count up to day X" (overall and per country) by binary search over
  prefix arrays, so the chart evaluates it per pixel column every frame instead of pre-binning.

**Errors are described, not stringified.** Repositories wrap every failure in `LoadFailure`
carrying an `AppError` (summary / detail / action / technical, plus `canRetry`), built by
`AppError.from(cause, source, url)`. `ui/ErrorPanel` discloses those three levels progressively.
New failure types should be classified there rather than surfaced as raw messages.

**History chart** (`ui/history/`): `TimelineChart` is a custom `Canvas` with its own gesture
handling (one-finger horizontal drag scrubs, vertical drag passes through to the list,
two fingers zoom/pan). All zoom, pan, clamp and axis-tick arithmetic is in the pure
`TimelineMath`, which is what the unit tests cover. `SpaceflightMilestones` (in
`data/History.kt`) is a curated list; each date must match a GCAT launch on that UTC day.

**"Explain in plain English"** (`bedrock/BedrockExplainer`) calls Amazon Bedrock `InvokeModel`
via the AWS SDK for Kotlin. Credentials come from Settings (`data/SettingsStore`,
SharedPreferences) with defaults from `BuildConfig`, which `app/build.gradle.kts` fills from
`local.properties` (`bedrock.*` keys) or `AWS_*` env vars. Those values are compiled into the
APK — CI builds deliberately have none.

**Test seams.** `AppEnvironment` (main source set) holds the clock, extra OkHttp interceptors
and an animation override; the ViewModel, repositories and UI (`LocalAppClock`) read it.
`DevEnvironment` has two implementations: `src/debug` serves recorded responses from
`app/src/debug/assets/fixtures` via `FixtureInterceptor` with a frozen clock; `src/release` is a
no-op, so none of this ships. Enable on a device with
`adb shell am start -n com.example.spacenewslaunchertracker/.MainActivity --ez fixtures true`
(add `--es fixtureScenario rate-limited|offline|server-error|bad-data` for failure states).
Image URLs are stripped from the fixtures so cards always show the procedural artwork.

**Screenshot tests.** `AppScreenshotTest` (Roborazzi + Robolectric, pinned to SDK 36 in
`app/src/test/resources/robolectric.properties`) launches the real activity in fixture mode
and compares against `app/src/test/screenshots/`. Its comparison tolerance exists because the
starfield AGSL shader rounds slightly differently on CI's x86 Linux than on Apple silicon; a
real UI change still fails. Re-record references after intended UI changes, and after
re-recording the fixtures (update `Fixtures.RECORDED_AT` to the recording time).

**Theme.** A fixed dark "deep space" palette (`ui/theme/Color.kt`, no dynamic colour). Extra
accents the Material scheme lacks come through `LocalSpaceAccents`; decorative animation is
gated by `LocalAmbientMotion` (off when the system disables animations or in fixture mode).
Several components in `ui/components/` were ported from the companion "Space Composify"
catalog.

## Repository conventions

- Work goes through feature branches and PRs into `main`.
