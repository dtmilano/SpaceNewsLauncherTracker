# Space Launches & News Tracker

A native Android app — Kotlin, Jetpack Compose, Material 3 — that counts down to upcoming
rocket launches and collects the latest spaceflight news, under an animated deep-space sky.

<p align="center">
  <img src="docs/screenshots/launches.png" alt="Upcoming launches" width="260">
  &nbsp;
  <img src="docs/screenshots/news.png" alt="Space news" width="260">
  &nbsp;
  <img src="docs/screenshots/settings.png" alt="Settings" width="260">
</p>

## Features

- **Upcoming launches** — a *Next liftoff* ring that fills over the final 24 hours, and a
  card per mission with a live `T-` clock, provider, status, rocket and pad, plus a link
  that opens the pad in Google Maps.
- **Explain in plain English with AI** — rewrites a technical mission description into a
  few jargon-free sentences using Amazon Bedrock. Each summary is cached, so a mission costs
  at most one model call.
- **Space news** — recent headlines with source, date and summary; tap through to the full
  article.
- **Launch history** — every orbital launch since Sputnik as a cumulative timeline, with the
  milestones of spaceflight marked on it. Drag across the chart (or use the slider) to see the
  total up to any date, pinch to zoom or jump to an era, and stack the curve by launching
  country.
- **Settings** — how many launches and articles to show, a live-countdown toggle, a cache
  refresh, and the Bedrock credentials.
- **Built to fail gracefully** — errors explain what happened, why, and what to do, with
  technical details on request and a retry; missing images fall back to generated artwork.

Many of the UI components come from **Space Composify**, a companion catalog of Jetpack
Compose techniques built on the same models and palette.

## Data sources

- **Upcoming launches** — [Launch Library 2](https://thespacedevs.com/llapi) (The Space Devs)
- **Space news** — [Spaceflight News API v4](https://spaceflightnewsapi.net)
- **Launch history** — [GCAT](https://planet4589.org/space/gcat/), Jonathan McDowell's General
  Catalog of Artificial Space Objects (`derived/launchlog.tsv`)

All are free and need no API key. Responses are cached for 15 minutes so the app stays
inside Launch Library 2's ~15 anonymous requests per hour; *Refresh now* in Settings clears
both caches and re-fetches immediately.

The history comes from GCAT rather than Launch Library 2 because LL2 pages its archive 100
launches at a time — about 75 requests for the whole history, five hours of its anonymous
allowance — while GCAT publishes the complete orbital launch log as a single file, updated
daily. It is about 5 MB, so it is downloaded only when the History tab is first opened, kept
for a day, and then revalidated with its ETag, so an unchanged file is not downloaded again.

### History tab

<p align="center">
  <img src="docs/screenshots/history/01-all-time.png" alt="All orbital launches to date" width="200">
  &nbsp;
  <img src="docs/screenshots/history/04-space-race-scrub-1961.png" alt="Zoomed to the Space Race, scrubbed to 1961" width="200">
  &nbsp;
  <img src="docs/screenshots/history/06-all-time-by-country.png" alt="Stacked by launching country" width="200">
  &nbsp;
  <img src="docs/screenshots/history/08-countries.png" alt="Launches per country" width="200">
</p>

A short screen recording is in
[`docs/screenshots/history/history-demo.mp4`](docs/screenshots/history/history-demo.mp4).

## Installing a prebuilt APK

Every push to `main` and every pull request is built by GitHub Actions, which publishes a
debug APK. To install one without building it yourself:

1. Open the repository's **Actions** tab and choose the **Build APK** workflow.
2. Open the latest successful run on `main` (green check).
3. Under **Artifacts**, download **app-debug**. You need to be signed in to GitHub, and
   artifacts are kept for 90 days by default.
4. Unzip it to get `app-debug.apk`.
5. Install it on a device running Android 13 or later:
   - with USB debugging on: `adb install app-debug.apk`, or
   - copy it to the device and open it, allowing installs from that app when asked.

Each CI run signs with its own debug key, so Android refuses to install one CI build over
another, or over a build from your own machine. Uninstall the existing app first
(`adb uninstall com.example.spacenewslaunchertracker`); this clears its settings.

CI builds contain no AWS credentials, so *Explain in plain English* needs them entered in
Settings.

## Building

Requires Android 13 (API 33) or later.

```bash
./gradlew :app:installDebug
```

The *Explain* feature needs AWS credentials with access to Amazon Bedrock. Enter them in
Settings, or pre-fill them at build time in `local.properties` (never committed):

```properties
bedrock.region=us-west-2
bedrock.modelId=us.anthropic.claude-haiku-4-5-20251001-v1:0
bedrock.accessKeyId=...
bedrock.secretAccessKey=...
bedrock.sessionToken=...        # temporary credentials only
```

Without that file the build falls back to the `AWS_REGION`, `BEDROCK_MODEL_ID`,
`AWS_ACCESS_KEY_ID`, `AWS_SECRET_ACCESS_KEY` and `AWS_SESSION_TOKEN` environment variables. Because the values
are compiled into the APK, don't share an APK built with real credentials.

### Recorded data and screenshot tests

Debug builds can run entirely on recorded API responses (`app/src/debug/assets/fixtures`)
with the clock frozen at the moment they were recorded, so the app looks the same on every
run. None of this is in release builds.

```bash
# The app on recorded data, on a device or emulator:
adb shell am start -n com.example.spacenewslaunchertracker/.MainActivity --ez fixtures true
# …or failing in a known way: rate-limited, offline, server-error, bad-data
adb shell am start -n com.example.spacenewslaunchertracker/.MainActivity \
    --ez fixtures true --es fixtureScenario rate-limited
```

The same mode drives the screenshot tests (`AppScreenshotTest`), which render the app with
Robolectric and compare it against the reference images in `app/src/test/screenshots` — no
emulator needed:

```bash
./gradlew verifyRoborazziDebug   # compare against the references (CI runs this)
./gradlew recordRoborazziDebug   # rewrite the references after an intended UI change
```

### On-device UI tests

`uitests/` drives the installed debug app from outside its process with
[AndroidViewClient](https://github.com/dtmilano/AndroidViewClient) and
[CulebraTester2](https://github.com/dtmilano/CulebraTester2-public): navigation, each
tab's content, settings, the failure scenarios, accessibility, rotation, and
whole-screen screenshots compared with reference (golden) screenshots in
`uitests/reference-screenshots/`. Every test starts a fresh activity
in the same recorded-data mode. They need a running emulator or device with the debug app
and both CulebraTester2 APKs installed, plus [mise](https://mise.jdx.dev), which provides
Python and the packages. CI does not run them.

```bash
cd uitests
mise run test                    # everything (sets up .venv and starts CulebraTester2 if needed)
mise run test:functional         # behaviour only
mise run test:screenshots        # screenshot comparisons only
mise run record                  # rewrite the device's reference screenshots after a UI change
mise run test -- -k history      # any pytest arguments after --
```

A screenshot mismatch writes `uitests/reports/<device>/<name>.diff.png` with the
differences boxed. See [uitests/README.md](uitests/README.md) for what is covered and
how screenshots tolerate the status bar, notifications and rendering noise.
