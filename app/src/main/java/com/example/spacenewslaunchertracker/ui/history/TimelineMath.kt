package com.example.spacenewslaunchertracker.ui.history

import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/**
 * The visible stretch of the timeline, in epoch days. Floats, so a pinch can move it by
 * fractions of a day and stay smooth.
 */
data class TimelineWindow(val start: Float, val end: Float) {
    val span: Float get() = end - start

    fun dayAt(fraction: Float): Float = start + fraction * span

    fun fractionOf(day: Float): Float = if (span <= 0f) 0f else (day - start) / span

    operator fun contains(day: Float): Boolean = day in start..end
}

/**
 * Pure arithmetic behind the History chart's zooming, panning and axes — kept out of the
 * composable so the behaviour at the edges (zooming past the limits, panning off the end)
 * is unit-testable. See `TimelineMathTest`.
 */
object TimelineMath {

    /** The closest the chart zooms in: a quarter of a year shows individual launches. */
    const val MIN_SPAN_DAYS = 90f

    /**
     * Zooms by [factor] (above 1 zooms in) around the point [focusFraction] of the way
     * across, so the day under the user's fingers stays under them, then clamps to [bounds].
     */
    fun zoom(
        window: TimelineWindow,
        focusFraction: Float,
        factor: Float,
        bounds: TimelineWindow,
        minSpan: Float = MIN_SPAN_DAYS,
    ): TimelineWindow {
        if (factor <= 0f || !factor.isFinite() || !focusFraction.isFinite()) return window
        val focusDay = window.dayAt(focusFraction)
        val span = (window.span / factor).coerceIn(min(minSpan, bounds.span), bounds.span)
        val start = focusDay - focusFraction * span
        return clamp(TimelineWindow(start, start + span), bounds)
    }

    /** Moves the window by [deltaDays] without changing its span, stopping at [bounds]. */
    fun pan(window: TimelineWindow, deltaDays: Float, bounds: TimelineWindow): TimelineWindow =
        if (!deltaDays.isFinite()) window
        else clamp(TimelineWindow(window.start + deltaDays, window.end + deltaDays), bounds)

    /** Shifts [window] back inside [bounds], shrinking it only if it is wider than them. */
    fun clamp(window: TimelineWindow, bounds: TimelineWindow): TimelineWindow {
        if (!window.start.isFinite() || !window.end.isFinite()) return bounds
        val span = min(window.span, bounds.span)
        var start = window.start
        if (start < bounds.start) start = bounds.start
        if (start + span > bounds.end) start = bounds.end - span
        return TimelineWindow(start, start + span)
    }

    /** A window of [span] days centred on [day], clamped to [bounds]. */
    fun centredOn(day: Float, span: Float, bounds: TimelineWindow): TimelineWindow =
        clamp(TimelineWindow(day - span / 2f, day + span / 2f), bounds)

    /**
     * Years between labelled ticks so labels are at least [minSpacingPx] apart; 0 means the
     * window is short enough to label months instead.
     */
    fun yearStep(spanDays: Float, widthPx: Float, minSpacingPx: Float): Int {
        if (widthPx <= 0f) return 10
        val pxPerYear = widthPx / (spanDays / DAYS_PER_YEAR)
        if (pxPerYear / 12f * 3f >= minSpacingPx && spanDays < 3 * DAYS_PER_YEAR) return 0
        return YEAR_STEPS.firstOrNull { it * pxPerYear >= minSpacingPx } ?: YEAR_STEPS.last()
    }

    /** Months between ticks when [yearStep] chose months. */
    fun monthStep(spanDays: Float, widthPx: Float, minSpacingPx: Float): Int {
        val pxPerMonth = widthPx / (spanDays / (DAYS_PER_YEAR / 12f))
        return MONTH_STEPS.firstOrNull { it * pxPerMonth >= minSpacingPx } ?: 6
    }

    /**
     * Round-numbered gridlines covering [low]..[high]: 1, 2 or 5 times a power of ten, about
     * [target] of them.
     */
    fun niceTicks(low: Float, high: Float, target: Int = 4): List<Float> {
        if (high <= low) return listOf(low)
        val rough = (high - low) / target
        val magnitude = 10f.pow(floor(log10(rough)))
        val step = listOf(1f, 2f, 5f, 10f).map { it * magnitude }.first { it >= rough }
        val first = ceil(low / step) * step
        return generateSequence(first) { it + step }.takeWhile { it <= high + step * 1e-3f }.toList()
    }

    /** The vertical range for the total curve: from just under the first visible value. */
    fun totalRange(lowCount: Int, highCount: Int): Pair<Float, Float> {
        val high = max(highCount, lowCount + 1).toFloat()
        val pad = (high - lowCount) * 0.06f
        return max(0f, lowCount - pad) to high + pad
    }

    const val DAYS_PER_YEAR = 365.2425f
    private val YEAR_STEPS = listOf(1, 2, 5, 10, 20, 25, 50)
    private val MONTH_STEPS = listOf(1, 2, 3, 6)
}
