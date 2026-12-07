package com.example.spacenewslaunchertracker

import com.example.spacenewslaunchertracker.ui.history.TimelineMath
import com.example.spacenewslaunchertracker.ui.history.TimelineWindow
import com.example.spacenewslaunchertracker.ui.history.periodsIn
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/** The History chart's zoom, pan and axis arithmetic, at the edges where it can go wrong. */
class TimelineMathTest {

    private val bounds = TimelineWindow(0f, 25_000f)

    @Test
    fun `zooming keeps the day under the fingers in place`() {
        val window = TimelineWindow(10_000f, 14_000f)
        val focusDay = window.dayAt(0.25f)
        val zoomed = TimelineMath.zoom(window, focusFraction = 0.25f, factor = 2f, bounds = bounds)

        assertEquals(2_000f, zoomed.span, 0.01f)
        assertEquals(focusDay, zoomed.dayAt(0.25f), 0.01f)
    }

    @Test
    fun `zoom stops at a quarter of a year and at the whole history`() {
        val tight = TimelineMath.zoom(TimelineWindow(10_000f, 10_200f), 0.5f, 100f, bounds)
        assertEquals(TimelineMath.MIN_SPAN_DAYS, tight.span, 0.01f)

        val wide = TimelineMath.zoom(TimelineWindow(10_000f, 14_000f), 0.5f, 0.01f, bounds)
        assertEquals(bounds, wide)
    }

    @Test
    fun `panning stops at either end without changing the span`() {
        val window = TimelineWindow(1_000f, 3_000f)
        val left = TimelineMath.pan(window, -5_000f, bounds)
        assertEquals(TimelineWindow(0f, 2_000f), left)

        val right = TimelineMath.pan(window, 50_000f, bounds)
        assertEquals(TimelineWindow(23_000f, 25_000f), right)
    }

    @Test
    fun `centring on a day near an edge stays inside the bounds`() {
        val window = TimelineMath.centredOn(100f, 2_000f, bounds)
        assertEquals(TimelineWindow(0f, 2_000f), window)
        assertTrue(1_000f in TimelineMath.centredOn(1_000f, 2_000f, bounds))
    }

    @Test
    fun `year labels thin out as the window widens`() {
        val wide = TimelineMath.yearStep(spanDays = 70 * 365f, widthPx = 1_000f, minSpacingPx = 130f)
        val narrow = TimelineMath.yearStep(spanDays = 10 * 365f, widthPx = 1_000f, minSpacingPx = 130f)
        val months = TimelineMath.yearStep(spanDays = 200f, widthPx = 1_000f, minSpacingPx = 130f)

        assertEquals(10, wide)
        assertEquals(2, narrow)
        assertEquals("short windows label months", 0, months)
    }

    @Test
    fun `gridlines land on round numbers`() {
        assertEquals(listOf(0f, 2_000f, 4_000f, 6_000f), TimelineMath.niceTicks(0f, 7_500f))
        assertEquals(listOf(600f, 700f, 800f), TimelineMath.niceTicks(560f, 830f, target = 3))
    }

    @Test
    fun `bars are calendar years for long windows and months for short ones`() {
        fun day(y: Int, m: Int, d: Int) = LocalDate.of(y, m, d).toEpochDay().toFloat()

        val years = periodsIn(TimelineWindow(day(1960, 6, 1), day(1970, 6, 1)))
        assertEquals(11, years.size)
        assertEquals(LocalDate.of(1960, 1, 1).toEpochDay().toInt(), years.first().first)
        assertEquals(LocalDate.of(1960, 12, 31).toEpochDay().toInt(), years.first().second)

        val months = periodsIn(TimelineWindow(day(1969, 1, 15), day(1969, 3, 10)))
        assertEquals(3, months.size)
        assertEquals(LocalDate.of(1969, 2, 28).toEpochDay().toInt(), months[1].second)
    }

    @Test
    fun `undefined gesture input leaves the window alone`() {
        val window = TimelineWindow(1_000f, 3_000f)
        assertEquals(window, TimelineMath.zoom(window, Float.NaN, 2f, bounds))
        assertEquals(window, TimelineMath.zoom(window, 0.5f, Float.NaN, bounds))
        assertEquals(window, TimelineMath.pan(window, Float.NaN, bounds))
        assertEquals(bounds, TimelineMath.clamp(TimelineWindow(Float.NaN, Float.NaN), bounds))
    }
}
