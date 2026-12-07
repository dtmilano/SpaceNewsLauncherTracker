package com.example.spacenewslaunchertracker

import android.content.Intent
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.dropbox.differ.SimpleImageComparator
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.RobolectricDeviceQualifiers
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.util.Locale
import java.util.TimeZone

/**
 * Screenshots of the whole app on recorded data, compared pixel for pixel against the
 * references in `src/test/screenshots`.
 *
 * Each test starts the real activity in fixture mode (see `DevEnvironment`): every API
 * request is answered from `src/debug/assets/fixtures`, the clock is frozen at the moment the
 * fixtures were recorded, and decorative animation is off. So the real ViewModel,
 * repositories, parsers and error mapping all run, and the result is identical every time.
 *
 *   ./gradlew recordRoborazziDebug   # write new references after an intended UI change
 *   ./gradlew verifyRoborazziDebug   # fail on any difference (CI)
 */
@OptIn(ExperimentalTestApi::class, ExperimentalRoborazziApi::class)
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "en-rUS-" + RobolectricDeviceQualifiers.Pixel7)
class AppScreenshotTest {

    @get:Rule
    val compose = createEmptyComposeRule()

    private var scenario: ActivityScenario<MainActivity>? = null

    @Before
    fun pinLocale() {
        // Number and date formatting follow these; pin them so references match anywhere.
        Locale.setDefault(Locale.US)
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"))
    }

    @After
    fun tearDown() {
        scenario?.close()
        AppEnvironment.reset()
    }

    private fun launch(scenarioName: FixtureScenario = FixtureScenario.Normal) {
        val intent = Intent(ApplicationProvider.getApplicationContext(), MainActivity::class.java)
            .putExtra(DevEnvironment.EXTRA_FIXTURES, true)
            .putExtra(DevEnvironment.EXTRA_SCENARIO, scenarioName.id)
        scenario = ActivityScenario.launch(intent)
    }

    private fun waitFor(text: String, substring: Boolean = false) =
        compose.waitUntilAtLeastOneExists(hasText(text, substring = substring), timeoutMillis = 15_000)

    private fun capture(name: String) =
        compose.onRoot().captureRoboImage("src/test/screenshots/$name.png", roborazziOptions = Tolerance)

    private companion object {
        /**
         * The starfield shader's floating-point maths rounds slightly differently on x86 Linux
         * (CI) than on Apple silicon, leaving faint specks in the background: ~0.1% of pixels,
         * nearly all within a few colour levels. So: per-pixel differences under ~4% are not
         * differences, and up to 0.01% of pixels (~260) may differ beyond that. A real change —
         * even one word of text — touches far more pixels than that, and still fails.
         */
        val Tolerance = RoborazziOptions(
            compareOptions = RoborazziOptions.CompareOptions(
                changeThreshold = 0.0001f,
                imageComparator = SimpleImageComparator(maxDistance = 0.04f),
            ),
        )
    }

    @Test
    fun launches() {
        launch()
        waitFor("NEXT LIFTOFF")
        capture("launches")
    }

    @Test
    fun news() {
        launch()
        compose.onNodeWithText("News").performClick()
        waitFor("Read full article ↗")
        capture("news")
    }

    @Test
    fun historyAllTime() {
        launch()
        compose.onNodeWithText("History").performClick()
        waitFor("Milestones")
        capture("history-all-time")
    }

    @Test
    fun historySpaceRaceByCountry() {
        launch()
        compose.onNodeWithText("History").performClick()
        waitFor("Milestones")
        compose.onNodeWithText("By country").performClick()
        compose.onNodeWithText("Space Race").performClick()
        compose.mainClock.advanceTimeBy(1_000)
        capture("history-space-race-by-country")
    }

    @Test
    fun settings() {
        launch()
        compose.onNodeWithText("Settings").performClick()
        waitFor("How much to show")
        capture("settings")
    }

    @Test
    fun launchesRateLimited() {
        launch(FixtureScenario.RateLimited)
        waitFor("is rate limiting this app", substring = true)
        capture("launches-rate-limited")
    }

    @Test
    fun newsOffline() {
        launch(FixtureScenario.Offline)
        compose.onNodeWithText("News").performClick()
        waitFor("No internet connection.")
        compose.onNodeWithText("What happened?").performClick()
        compose.mainClock.advanceTimeBy(500)
        capture("news-offline-detail")
    }

    @Test
    fun historyUnreadable() {
        launch(FixtureScenario.BadData)
        compose.onNodeWithText("History").performClick()
        waitFor("sent data this app couldn't read", substring = true)
        capture("history-bad-data")
    }
}
