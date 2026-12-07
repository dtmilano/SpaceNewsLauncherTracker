package com.example.spacenewslaunchertracker

import android.content.Context
import android.content.Intent
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset

/**
 * Debug-only switches for reproducible runs, set from the launch intent:
 *
 * ```
 * adb shell am start -n com.example.spacenewslaunchertracker/.MainActivity \
 *     --ez fixtures true                          # recorded API responses, no network
 *     --es fixtureScenario rate-limited           # optional: a failure scenario
 *     --es fixedNow 2026-12-06T12:00:00Z          # optional: freeze the clock elsewhere
 * ```
 *
 * With `fixtures`, every API request is answered from `src/debug/assets/fixtures`, the clock
 * is frozen at [Fixtures.RECORDED_AT] (or `fixedNow`), and decorative animation is off — so
 * the app looks the same on every run, which is what screenshot tests need. None of this
 * exists in release builds (see `src/release`).
 */
object DevEnvironment {
    const val EXTRA_FIXTURES = "fixtures"
    const val EXTRA_SCENARIO = "fixtureScenario"
    const val EXTRA_FIXED_NOW = "fixedNow"

    /** Whether the current environment came from a launch intent, and so may be undone by one. */
    private var fromIntent = false

    fun configure(context: Context, intent: Intent?) {
        if (intent?.getBooleanExtra(EXTRA_FIXTURES, false) != true) {
            // A normal launch into a process that a fixture launch left behind goes back to
            // the real network and clock. Environments set directly by a test are left alone.
            if (fromIntent) {
                AppEnvironment.reset()
                fromIntent = false
            }
            return
        }
        fromIntent = true
        val scenario = intent.getStringExtra(EXTRA_SCENARIO)
            ?.let { name -> FixtureScenario.entries.firstOrNull { it.id == name } }
            ?: FixtureScenario.Normal
        val now = intent.getStringExtra(EXTRA_FIXED_NOW)
            ?.let { runCatching { Instant.parse(it) }.getOrNull() }
            ?: Fixtures.RECORDED_AT
        useFixtures(context, scenario, now)
    }

    /** Also the entry point for tests that set the environment up directly. */
    fun useFixtures(
        context: Context,
        scenario: FixtureScenario = FixtureScenario.Normal,
        now: Instant = Fixtures.RECORDED_AT,
    ) {
        AppEnvironment.clock = Clock.fixed(now, ZoneOffset.UTC)
        AppEnvironment.httpInterceptors = listOf(FixtureInterceptor(context.applicationContext.assets, scenario))
        AppEnvironment.ambientMotion = false
        AppEnvironment.liveClock = false
    }
}
