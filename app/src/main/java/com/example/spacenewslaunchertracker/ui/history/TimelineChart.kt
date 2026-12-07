package com.example.spacenewslaunchertracker.ui.history

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.spacenewslaunchertracker.data.LaunchCountry
import com.example.spacenewslaunchertracker.data.LaunchHistory
import com.example.spacenewslaunchertracker.data.Milestone
import com.example.spacenewslaunchertracker.ui.theme.NebulaViolet
import com.example.spacenewslaunchertracker.ui.theme.PlasmaCyan
import com.example.spacenewslaunchertracker.ui.theme.SparkleYellow
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * The cumulative launch curve.
 *
 * Nothing is pre-binned: every frame asks [LaunchHistory] for the count at the day under
 * each pair of pixel columns, which is a binary search, so the curve is exact at any zoom —
 * from 69 years down to a quarter, where individual launches show as steps.
 *
 * Gestures, chosen so the chart can live inside a scrolling list:
 *  - one finger, horizontally: scrub — pick the day whose total the readout shows;
 *  - one finger, vertically: ignored here, so the list scrolls;
 *  - tap: pick that day;
 *  - two fingers: pinch to zoom around the fingers, and drag to pan.
 */
@Composable
fun TimelineChart(
    history: LaunchHistory,
    window: TimelineWindow,
    selectedDay: Int,
    byCountry: Boolean,
    milestones: List<Milestone>,
    highlighted: Milestone?,
    description: String,
    onScrub: (epochDay: Int) -> Unit,
    onTransform: (focusFraction: Float, zoom: Float, panFraction: Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    val measurer = rememberTextMeasurer()
    val scheme = MaterialTheme.colorScheme
    val currentWindow by rememberUpdatedState(window)
    val scrub by rememberUpdatedState(onScrub)
    val transform by rememberUpdatedState(onTransform)

    Canvas(
        modifier = modifier
            .semantics { contentDescription = description }
            .pointerInput(Unit) {
                val plot = { width: Float -> plotBounds(width, size.height.toFloat(), density) }
                fun dayAtX(x: Float): Int {
                    val (left, right) = plot(size.width.toFloat()).let { it.left to it.right }
                    val fraction = ((x - left) / (right - left)).coerceIn(0f, 1f)
                    return currentWindow.dayAt(fraction).roundToInt()
                }

                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    var mode = Gesture.Undecided
                    var travel = Offset.Zero
                    do {
                        val event = awaitPointerEvent()
                        val pressed = event.changes.filter { it.pressed }
                        if (pressed.size >= 2) mode = Gesture.Transform
                        when (mode) {
                            Gesture.Transform -> {
                                // As fingers lift, fewer than two remain and the centroid is
                                // undefined (NaN); those last events carry no transform.
                                val centroid = event.calculateCentroid(useCurrent = true)
                                if (pressed.size >= 2 && centroid.isSpecified) {
                                    val bounds = plot(size.width.toFloat())
                                    val focus = ((centroid.x - bounds.left) / bounds.width).coerceIn(0f, 1f)
                                    transform(focus, event.calculateZoom(), event.calculatePan().x / bounds.width)
                                }
                                event.changes.forEach { it.consume() }
                            }

                            Gesture.Undecided -> {
                                travel += pressed.firstOrNull()?.positionChange() ?: Offset.Zero
                                when {
                                    abs(travel.x) > viewConfiguration.touchSlop && abs(travel.x) > abs(travel.y) -> {
                                        mode = Gesture.Scrub
                                        pressed.firstOrNull()?.let { scrub(dayAtX(it.position.x)); it.consume() }
                                    }
                                    abs(travel.y) > viewConfiguration.touchSlop -> mode = Gesture.Scroll
                                }
                            }

                            Gesture.Scrub -> pressed.firstOrNull()?.let {
                                scrub(dayAtX(it.position.x))
                                it.consume()
                            }

                            Gesture.Scroll -> Unit
                        }
                    } while (event.changes.any { it.pressed })
                    // A tap picks the day under it.
                    if (mode == Gesture.Undecided) scrub(dayAtX(down.position.x))
                }
            },
    ) {
        val bounds = plotBounds(size.width, size.height, density)
        val palette = ChartPalette(
            grid = scheme.outlineVariant,
            label = scheme.onSurfaceVariant,
            crosshair = scheme.onSurface,
        )
        drawTimeline(
            history, window, selectedDay, byCountry, milestones, highlighted, bounds, measurer,
            palette,
        )
    }
}

private enum class Gesture { Undecided, Scrub, Scroll, Transform }

private data class ChartPalette(val grid: Color, val label: Color, val crosshair: Color)

/** The plot area inside the canvas: room on the left for counts, below for years, above for milestone labels. */
private data class PlotBounds(val left: Float, val top: Float, val right: Float, val bottom: Float) {
    val width: Float get() = right - left
    val height: Float get() = bottom - top
}

private fun plotBounds(width: Float, height: Float, density: Float) = PlotBounds(
    left = 40f * density,
    top = 34f * density,
    right = width - 10f * density,
    bottom = height - 22f * density,
)

private val LabelFormat = DateTimeFormatter.ofPattern("MMM yyyy")

private fun DrawScope.drawTimeline(
    history: LaunchHistory,
    window: TimelineWindow,
    selectedDay: Int,
    byCountry: Boolean,
    milestones: List<Milestone>,
    highlighted: Milestone?,
    plot: PlotBounds,
    measurer: TextMeasurer,
    palette: ChartPalette,
) {
    if (plot.width <= 0f || plot.height <= 0f) return
    fun xOf(day: Float) = plot.left + window.fractionOf(day) * plot.width

    // Sample the curve every two pixels.
    val step = 2f
    val columns = (plot.width / step).toInt() + 1
    val sampleDays = IntArray(columns) { window.dayAt(it * step / plot.width).roundToInt() }

    val lowCount = if (byCountry) 0 else history.totalUpTo(window.start.toInt())
    val highCount = history.totalUpTo(window.end.toInt())
    val (yLow, yHigh) = if (byCountry) 0f to highCount * 1.06f + 1f else TimelineMath.totalRange(lowCount, highCount)
    fun yOf(count: Float) = plot.bottom - (count - yLow) / (yHigh - yLow) * plot.height

    val labelStyle = TextStyle(color = palette.label, fontSize = 10.sp)

    // Gridlines and counts.
    for (tick in TimelineMath.niceTicks(yLow, yHigh)) {
        val y = yOf(tick)
        if (y < plot.top - 1f || y > plot.bottom + 1f) continue
        drawLine(palette.grid, Offset(plot.left, y), Offset(plot.right, y), strokeWidth = 1f)
        val text = measurer.measure(formatCount(tick.roundToInt()), labelStyle)
        drawText(text, topLeft = Offset(plot.left - text.size.width - 6.dp.toPx(), y - text.size.height / 2f))
    }

    if (byCountry) {
        drawStacked(history, sampleDays, plot, step, ::yOf)
    } else {
        drawCadenceBars(history, window, plot, ::xOf)
        drawTotal(history, sampleDays, plot, step, ::yOf)
    }

    drawMilestones(history, milestones, highlighted, window, plot, measurer, ::xOf, ::yOf, byCountry)
    drawYearAxis(window, plot, measurer, labelStyle, palette)

    // Crosshair on the selected day.
    if (selectedDay.toFloat() in window) {
        val x = xOf(selectedDay.toFloat())
        drawLine(
            palette.crosshair.copy(alpha = 0.7f), Offset(x, plot.top), Offset(x, plot.bottom),
            strokeWidth = 1.5.dp.toPx(),
        )
        val y = yOf(history.totalUpTo(selectedDay).toFloat())
        drawCircle(Color.Black, radius = 6.dp.toPx(), center = Offset(x, y))
        drawCircle(PlasmaCyan, radius = 4.5.dp.toPx(), center = Offset(x, y))
    }
}

/** The total as a line over a fading fill. */
private fun DrawScope.drawTotal(
    history: LaunchHistory,
    sampleDays: IntArray,
    plot: PlotBounds,
    step: Float,
    yOf: (Float) -> Float,
) {
    val line = Path()
    sampleDays.forEachIndexed { i, day ->
        val point = Offset(plot.left + i * step, yOf(history.totalUpTo(day).toFloat()))
        if (i == 0) line.moveTo(point.x, point.y) else line.lineTo(point.x, point.y)
    }
    val fill = Path().apply {
        addPath(line)
        lineTo(plot.left + (sampleDays.size - 1) * step, plot.bottom)
        lineTo(plot.left, plot.bottom)
        close()
    }
    drawPath(
        fill,
        Brush.verticalGradient(
            listOf(PlasmaCyan.copy(alpha = 0.32f), PlasmaCyan.copy(alpha = 0.02f)),
            startY = plot.top, endY = plot.bottom,
        ),
    )
    drawPath(line, PlasmaCyan, style = Stroke(width = 2.dp.toPx(), join = StrokeJoin.Round))
}

/** One band per country, stacked in `LaunchCountry` order so the bands never cross. */
private fun DrawScope.drawStacked(
    history: LaunchHistory,
    sampleDays: IntArray,
    plot: PlotBounds,
    step: Float,
    yOf: (Float) -> Float,
) {
    val countries = LaunchCountry.entries
    // running[i][k]: launches by countries 0..k up to sample i.
    val running = Array(sampleDays.size) { i ->
        val counts = history.countsUpTo(sampleDays[i])
        IntArray(countries.size).also { sums ->
            var total = 0
            for (k in countries.indices) {
                total += counts[k]
                sums[k] = total
            }
        }
    }
    // Draw the largest stack first, then each smaller one over it.
    for (k in countries.indices.reversed()) {
        val path = Path()
        running.forEachIndexed { i, sums ->
            val x = plot.left + i * step
            val y = yOf(sums[k].toFloat())
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        path.lineTo(plot.left + (running.size - 1) * step, plot.bottom)
        path.lineTo(plot.left, plot.bottom)
        path.close()
        drawPath(path, countryColor(countries[k]))
    }
}

/**
 * Launches per year (per month when zoomed in), as faint bars along the bottom on their own
 * scale — the cadence behind the curve's slope.
 */
private fun DrawScope.drawCadenceBars(
    history: LaunchHistory,
    window: TimelineWindow,
    plot: PlotBounds,
    xOf: (Float) -> Float,
) {
    val periods = periodsIn(window)
    if (periods.isEmpty()) return
    val counts = periods.map { (from, to) -> history.countBetween(from, to) }
    val peak = max(1, counts.max())
    val area = plot.height * 0.28f
    val gap = 1.dp.toPx()
    periods.forEachIndexed { index, (from, to) ->
        val left = xOf(from.toFloat()).coerceAtLeast(plot.left)
        val right = xOf(to + 1f).coerceAtMost(plot.right)
        if (right - left <= gap) return@forEachIndexed
        val height = counts[index] / peak.toFloat() * area
        drawRoundRect(
            NebulaViolet.copy(alpha = 0.38f),
            topLeft = Offset(left + gap / 2, plot.bottom - height),
            size = Size(right - left - gap, height),
            cornerRadius = CornerRadius(1.dp.toPx()),
        )
    }
}

/** Calendar years — or months for windows under about eight years — overlapping [window]. */
internal fun periodsIn(window: TimelineWindow): List<Pair<Int, Int>> {
    val first = LocalDate.ofEpochDay(window.start.toLong())
    val last = LocalDate.ofEpochDay(window.end.toLong())
    val monthly = window.span < 8 * TimelineMath.DAYS_PER_YEAR
    return buildList {
        var cursor = if (monthly) first.withDayOfMonth(1) else first.withDayOfYear(1)
        while (!cursor.isAfter(last)) {
            val next = if (monthly) cursor.plusMonths(1) else cursor.plusYears(1)
            add(cursor.toEpochDay().toInt() to next.toEpochDay().toInt() - 1)
            cursor = next
        }
    }
}

/** Dashed rules at each milestone, a marker on the curve, and labels where they fit. */
private fun DrawScope.drawMilestones(
    history: LaunchHistory,
    milestones: List<Milestone>,
    highlighted: Milestone?,
    window: TimelineWindow,
    plot: PlotBounds,
    measurer: TextMeasurer,
    xOf: (Float) -> Float,
    yOf: (Float) -> Float,
    byCountry: Boolean,
) {
    val dash = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 4.dp.toPx()))
    val visible = milestones.filter { it.epochDay.toFloat() in window }
    // Two label rows. The highlighted milestone is placed first so it is always labelled;
    // the rest take the first row where they overlap nothing, or go unlabelled.
    val gap = 6.dp.toPx()
    val rows = List(2) { ArrayList<ClosedFloatingPointRange<Float>>() }
    val placed = HashMap<Milestone, Int>()
    val labelOrder = listOfNotNull(highlighted?.takeIf { it in visible }) +
        visible.filter { it != highlighted }
    for (milestone in labelOrder) {
        val x = xOf(milestone.epochDay.toFloat())
        val width = measurer.measure(milestone.shortTitle, milestoneStyle(milestone == highlighted)).size.width
        val left = (x - width / 2f).coerceIn(0f, size.width - width)
        val span = (left - gap)..(left + width + gap)
        val row = rows.indexOfFirst { taken -> taken.none { it.start < span.endInclusive && span.start < it.endInclusive } }
        if (row >= 0) {
            rows[row] += span
            placed[milestone] = row
        }
    }

    for (milestone in visible) {
        val isHighlighted = milestone == highlighted
        val x = xOf(milestone.epochDay.toFloat())
        if (isHighlighted) {
            drawLine(
                SparkleYellow.copy(alpha = 0.95f), Offset(x, plot.top), Offset(x, plot.bottom),
                strokeWidth = 1.5.dp.toPx(), pathEffect = dash, cap = StrokeCap.Round,
            )
        } else {
            // Only a tick under the labels: 26 full-height rules would hatch the chart.
            drawLine(
                SparkleYellow.copy(alpha = 0.55f), Offset(x, plot.top - 4.dp.toPx()),
                Offset(x, plot.top + 6.dp.toPx()), strokeWidth = 1.dp.toPx(), cap = StrokeCap.Round,
            )
        }
        if (!byCountry) {
            val y = yOf(history.totalUpTo(milestone.epochDay).toFloat())
            val radius = if (isHighlighted) 5.dp.toPx() else 3.dp.toPx()
            drawCircle(SparkleYellow, radius = radius, center = Offset(x, y))
        }
        placed[milestone]?.let { row ->
            val layout = measurer.measure(milestone.shortTitle, milestoneStyle(isHighlighted))
            val left = (x - layout.size.width / 2f).coerceIn(0f, size.width - layout.size.width)
            drawText(layout, topLeft = Offset(left, row * 14.dp.toPx() + 2.dp.toPx()))
        }
    }
}

private fun milestoneStyle(highlighted: Boolean) = TextStyle(
    color = if (highlighted) SparkleYellow else SparkleYellow.copy(alpha = 0.75f),
    fontSize = 10.sp,
    fontWeight = if (highlighted) FontWeight.Bold else FontWeight.Medium,
)

/** Year labels — or month labels when zoomed in — under the plot. */
private fun DrawScope.drawYearAxis(
    window: TimelineWindow,
    plot: PlotBounds,
    measurer: TextMeasurer,
    style: TextStyle,
    palette: ChartPalette,
) {
    val minSpacing = 52.dp.toPx()
    val yearStep = TimelineMath.yearStep(window.span, plot.width, minSpacing)
    val first = LocalDate.ofEpochDay(window.start.toLong())
    val last = LocalDate.ofEpochDay(window.end.toLong())
    val ticks = buildList {
        if (yearStep == 0) {
            val monthStep = TimelineMath.monthStep(window.span, plot.width, minSpacing)
            var cursor = first.withDayOfMonth(1).plusMonths(1)
            while ((cursor.monthValue - 1) % monthStep != 0) cursor = cursor.plusMonths(1)
            while (!cursor.isAfter(last)) {
                add(cursor to LabelFormat.format(cursor))
                cursor = cursor.plusMonths(monthStep.toLong())
            }
        } else {
            var year = (first.year / yearStep + 1) * yearStep
            while (year <= last.year) {
                add(LocalDate.of(year, 1, 1) to year.toString())
                year += yearStep
            }
        }
    }
    for ((date, label) in ticks) {
        val x = plot.left + window.fractionOf(date.toEpochDay().toFloat()) * plot.width
        if (x < plot.left || x > plot.right) continue
        drawLine(palette.grid, Offset(x, plot.bottom), Offset(x, plot.bottom + 4.dp.toPx()), strokeWidth = 1f)
        val text = measurer.measure(label, style)
        val left = (x - text.size.width / 2f).coerceIn(0f, size.width - text.size.width)
        drawText(text, topLeft = Offset(left, plot.bottom + 6.dp.toPx()))
    }
}
