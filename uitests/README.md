# On-device UI tests

Black-box tests that drive the installed app from outside its process, the way a user
or a screen reader meets it, with [AndroidViewClient](https://github.com/dtmilano/AndroidViewClient)
and [CulebraTester2](https://github.com/dtmilano/CulebraTester2-public) as its backend.
They complement the in-process tests in `app/src/test` and `app/src/androidTest`.
CI does not run them, because they need a device.

## Running

Needs [mise](https://mise.jdx.dev), `adb`, and a device or emulator with the debug app
and both CulebraTester2 APKs installed. Everything else comes from mise:

```bash
cd uitests
mise run test                      # everything; installs .venv on first use, starts CulebraTester2
mise run test:functional           # behaviour only
mise run test:screenshots          # screenshot comparisons only
mise run test -- -k history -x     # any pytest arguments after --
mise run record                    # re-record the reference screenshots after an intended UI change
mise run install                   # build this checkout's debug APK and install it
mise tasks                         # the full list
```

With several devices attached, set `ANDROID_SERIAL` (or pass `--serial`).

The session stops at once, with the command that fixes it, if the CulebraTester2 server
does not answer or the app is missing or not a debug build.

## How a test starts

Every test gets a **fresh activity**: the process is force-stopped, its data cleared
(`pm clear`), and `MainActivity` launched in **fixture mode** (`--ez fixtures true`).
Fixture mode exists only in debug builds. It serves the recorded responses in
`app/src/debug/assets/fixtures` and freezes the app's clock at the recording time, so content
and countdowns are the same on every run and nothing reaches the network. Failure tests
start with `--es fixtureScenario offline|rate-limited|server-error|bad-data` instead.

## What is covered

| File | Aspect |
|---|---|
| `test_app_launch.py` | APK installed as a debug build; clean start on Launches; Back leaves the app |
| `test_navigation.py` | every tab reachable, its own title and content, selected item not clickable |
| `test_launches.py` | hero matches the first card, frozen countdown, countdown order, maps link names its pad, Explain without credentials |
| `test_news.py` | article card structure, newest first |
| `test_history.py` | totals at the frozen today, era presets rescale the chart, date slider, Total/By country |
| `test_settings.py` | defaults, the launch-count slider limits the list, a setting persists across restarts and resets on a fresh install |
| `test_errors.py` | all four failure scenarios, three-level error disclosure, retry |
| `test_accessibility.py` | every interactive node has a text, description or id; 48dp touch targets; unique test tags |
| `test_rotation.py` | the selected tab survives rotation; landscape layout |
| `test_screenshots.py` | whole-screen comparisons of eight states |
| `test_screenshot_compare.py` | the comparison itself, on synthetic images (no device) |

Selectors use the Compose test tags that `MainActivity` publishes as `resource-id`
(`ui/TestTags.kt`); only the error panel, which has no tags, is matched by text.

## Screenshots

The approved images are the **reference screenshots**, often called *golden* screenshots: the
known-good baseline every run is compared against. They are kept per device profile in
`reference-screenshots/<model>-<size>-<dpi>dpi-api<sdk>/`, because the same screen renders
differently on another emulator. They are committed, and change only through
`mise run record`, after an intended UI change or for a new profile. Everything a run
generates goes to `reports/`, which is git-ignored.

What a comparison tolerates:

- **System bars are masked.** The status and navigation bar frames are read from
  `dumpsys window` on every capture, so the clock, battery, signal and notification icons
  never count, whether the bars are visible or not.
- **Transient overlays get re-captures.** On a mismatch it captures again, up to three
  times, two seconds apart, so a heads-up notification or toast that clears by itself
  does not fail the run.
- **Rendering noise.** A pixel counts as different only past 24/255 in some channel, and
  up to 0.05% of the unmasked pixels may differ.

A mismatch writes `reports/<profile>/<name>.diff.png`, with the reference, the actual
screen and a heat map side by side. Each differing region is boxed and numbered on all
three, and the masked areas are hatched. The raw capture is saved as `<name>.actual.png`.

## A known UiAutomator limitation

After some in-place Compose updates, UiAutomator keeps returning the old nodes even
though the screen shows the new state: in dumps and in selector waits alike. Seen with
a slider's value label, the History readout while scrubbing, and the error panel
collapsing. Added nodes do appear; changed text and removed nodes do not, until the
subtree is replaced or the window list changes. Tests that check those updates ask
for `device.hierarchy(fresh=True)`, which opens and closes the notification shade
first (`Device.refresh_tree`).
