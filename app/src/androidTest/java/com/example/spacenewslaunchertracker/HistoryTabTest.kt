package com.example.spacenewslaunchertracker

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pinch
import androidx.compose.ui.test.swipeLeft
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.spacenewslaunchertracker.data.HistoricLaunch
import com.example.spacenewslaunchertracker.data.HistoryState
import com.example.spacenewslaunchertracker.data.LaunchCountry
import com.example.spacenewslaunchertracker.data.LaunchHistory
import com.example.spacenewslaunchertracker.ui.history.CHART_TAG
import com.example.spacenewslaunchertracker.ui.history.HistoryTab
import com.example.spacenewslaunchertracker.ui.theme.SpaceNewsLauncherTrackerTheme
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate

/**
 * The History tab's gestures on a real device: pinch to zoom, drag to scrub, and the two
 * toggles. Multi-touch cannot be driven through `adb input`, which is why this is a test.
 */
@RunWith(AndroidJUnit4::class)
class HistoryTabTest {

    @get:Rule
    val compose = createComposeRule()

    /** A launch every ten days from Sputnik to 2026, cycling through the countries. */
    private val history = LaunchHistory(
        generateSequence(LocalDate.of(1957, 10, 4)) { it.plusDays(10) }
            .takeWhile { it.year < 2026 }
            .mapIndexed { i, date ->
                HistoricLaunch(
                    epochDay = date.toEpochDay().toInt(),
                    country = LaunchCountry.entries[i % LaunchCountry.entries.size],
                    succeeded = true,
                    vehicle = "Rocket $i",
                    payload = null,
                )
            }
            .toList(),
        updated = "2026 Dec 6",
    )

    @Before
    fun show() {
        compose.setContent {
            SpaceNewsLauncherTrackerTheme(ambientMotion = false) {
                HistoryTab(state = HistoryState(history = history), onFirstShown = {}, onRetry = {})
            }
        }
    }

    @Test
    fun opensOnTheAllTimeTotal() {
        compose.onNodeWithText("ALL ORBITAL LAUNCHES TO DATE").assertExists()
        compose.onNodeWithText("Drag across the chart to pick a date · pinch to zoom").assertExists()
    }

    @Test
    fun draggingAcrossTheChartPicksAnEarlierDate() {
        compose.onNodeWithTag(CHART_TAG).performTouchInput { swipeLeft(startX = right - 20f, endX = left + width * 0.2f) }
        compose.onNodeWithText("ORBITAL LAUNCHES UP TO").assertExists()
    }

    @Test
    fun pinchingOutZoomsIn() {
        compose.onNodeWithTag(CHART_TAG).performTouchInput {
            pinch(
                start0 = center - Offset(40f, 0f),
                end0 = center - Offset(width * 0.45f, 0f),
                start1 = center + Offset(40f, 0f),
                end1 = center + Offset(width * 0.45f, 0f),
                durationMillis = 500,
            )
        }
        // Zoomed in, the hint names the visible years instead.
        compose.onNodeWithText("drag to pick a date, pinch to zoom, two fingers to pan", substring = true)
            .assertExists()
    }

    @Test
    fun byCountryShowsTheLegend() {
        compose.onNodeWithText("By country").performClick()
        compose.onNodeWithText("Soviet Union").assertExists()
    }

    @Test
    fun countriesListBreaksDownTheTotal() {
        compose.onNodeWithText("Countries").performClick()
        compose.onNodeWithText("By launching country, up to", substring = true).assertExists()
    }
}
