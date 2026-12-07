package com.example.spacenewslaunchertracker

import androidx.compose.runtime.staticCompositionLocalOf
import okhttp3.Interceptor
import java.time.Clock

/**
 * The few things the app takes from the outside world that a test needs to pin down: the
 * clock, the network, and whether decorative animation runs.
 *
 * Production never changes these. Debug builds can, through `DevEnvironment` (in
 * `src/debug`; a no-op in `src/release`), which serves recorded API responses and freezes
 * the clock so screenshots are identical on every run. Values are read when the ViewModel
 * and its repositories are created, so they must be set before the first activity starts.
 */
object AppEnvironment {
    /** "Now", for countdowns, the history's "today", and error timestamps. */
    @Volatile var clock: Clock = Clock.systemUTC()

    /**
     * Extra OkHttp application interceptors for the API clients. An interceptor that answers
     * without calling `proceed` replaces the network entirely.
     */
    @Volatile var httpInterceptors: List<Interceptor> = emptyList()

    /** Forces the starfield and glows off (false) or on (true); null follows the system. */
    @Volatile var ambientMotion: Boolean? = null

    /**
     * Whether the launch clocks tick every second. Off under a frozen clock, where ticking
     * would only re-read the same instant.
     */
    @Volatile var liveClock: Boolean = true

    /** Back to production behaviour. */
    fun reset() {
        clock = Clock.systemUTC()
        httpInterceptors = emptyList()
        ambientMotion = null
        liveClock = true
    }
}

/** [AppEnvironment.clock], for composables. */
val LocalAppClock = staticCompositionLocalOf<Clock> { Clock.systemUTC() }
