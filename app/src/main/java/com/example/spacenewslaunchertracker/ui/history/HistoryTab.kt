package com.example.spacenewslaunchertracker.ui.history

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.spacenewslaunchertracker.LocalAppClock
import com.example.spacenewslaunchertracker.data.HistoryState
import com.example.spacenewslaunchertracker.data.LaunchCountry
import com.example.spacenewslaunchertracker.data.LaunchHistory
import com.example.spacenewslaunchertracker.data.Milestone
import com.example.spacenewslaunchertracker.data.SpaceflightMilestones
import com.example.spacenewslaunchertracker.ui.ErrorPanel
import com.example.spacenewslaunchertracker.ui.GlassCard
import com.example.spacenewslaunchertracker.ui.LoadingPane
import com.example.spacenewslaunchertracker.ui.TestTags
import com.example.spacenewslaunchertracker.ui.theme.AuroraGreen
import com.example.spacenewslaunchertracker.ui.theme.DeepSpaceMagenta
import com.example.spacenewslaunchertracker.ui.theme.IgnitionAmber
import com.example.spacenewslaunchertracker.ui.theme.NebulaViolet
import com.example.spacenewslaunchertracker.ui.theme.PlasmaCyan
import com.example.spacenewslaunchertracker.ui.theme.SparkleYellow
import com.example.spacenewslaunchertracker.ui.theme.SolarFlare
import com.example.spacenewslaunchertracker.ui.theme.StarlightMuted
import kotlinx.coroutines.launch
import java.text.NumberFormat
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Every orbital launch since Sputnik, as a cumulative timeline.
 *
 * The readout answers "how many launches had there been by this day?" for whichever day is
 * selected — by dragging across the chart, tapping it, using the slider, or tapping a
 * milestone. The chart zooms with a pinch or the era chips, and can stack the total by
 * launching country.
 */
@Composable
fun HistoryTab(
    state: HistoryState,
    onFirstShown: () -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // The 5 MB download happens only once someone actually opens this tab.
    LaunchedEffect(Unit) { onFirstShown() }

    val history = state.history
    when {
        history == null && state.error != null -> Box(
            modifier.fillMaxSize().padding(16.dp),
            contentAlignment = Alignment.Center,
        ) {
            ErrorPanel(state.error, isRetrying = state.isLoading, onRetry = onRetry)
        }

        history == null -> LoadingPane("Downloading every orbital launch since 1957…", modifier)

        // Only on this branch: the tag means the 5 MB log has finished parsing and the
        // chart is drawn, which the "Launch History" header does not.
        else -> HistoryContent(history, state, onRetry, modifier.testTag(TestTags.TAB_HISTORY))
    }
}

/** Test tag of the timeline chart, for instrumented gesture tests. */
const val CHART_TAG = "history-timeline-chart"

/** Zoom presets: the eras people actually ask about. */
private enum class Era(val label: String, val from: LocalDate?, val to: LocalDate?) {
    All("All time", null, null),
    SpaceRace("Space Race", LocalDate.of(1957, 1, 1), LocalDate.of(1976, 1, 1)),
    Shuttle("Shuttle era", LocalDate.of(1981, 1, 1), LocalDate.of(2012, 1, 1)),
    Recent("Last 10 years", null, null),
}

@Composable
private fun HistoryContent(
    history: LaunchHistory,
    state: HistoryState,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val clock = LocalAppClock.current
    val today = remember(clock) { LocalDate.now(clock.withZone(ZoneOffset.UTC)).toEpochDay().toInt() }
    // A little air either side of the data so the first and last launches are not on the edge.
    val bounds = remember(history) {
        TimelineWindow(history.firstDay - 120f, maxOf(today, history.lastDay) + 120f)
    }

    var windowStart by rememberSaveable { mutableFloatStateOf(bounds.start) }
    var windowEnd by rememberSaveable { mutableFloatStateOf(bounds.end) }
    val window = TimelineWindow(windowStart, windowEnd)
    var selectedDay by rememberSaveable { mutableIntStateOf(today) }
    var byCountry by rememberSaveable { mutableStateOf(false) }
    var showCountries by rememberSaveable { mutableStateOf(false) }
    var pinned by rememberSaveable { mutableStateOf<Int?>(null) }

    val scope = rememberCoroutineScope()
    val animation = remember { Animatable(0f) }

    fun setWindow(target: TimelineWindow) {
        val clamped = TimelineMath.clamp(target, bounds)
        windowStart = clamped.start
        windowEnd = clamped.end
    }

    fun animateTo(target: TimelineWindow) {
        val from = TimelineWindow(windowStart, windowEnd)
        val to = TimelineMath.clamp(target, bounds)
        scope.launch {
            animation.snapTo(0f)
            animation.animateTo(1f, tween(450)) {
                setWindow(
                    TimelineWindow(
                        from.start + (to.start - from.start) * value,
                        from.end + (to.end - from.end) * value,
                    ),
                )
            }
        }
    }

    fun eraWindow(era: Era): TimelineWindow = when (era) {
        Era.All -> bounds
        Era.Recent -> TimelineWindow(today - 10 * TimelineMath.DAYS_PER_YEAR, bounds.end)
        else -> TimelineWindow(era.from!!.toEpochDay().toFloat(), era.to!!.toEpochDay().toFloat())
    }

    // The milestone the readout talks about: one tapped in the list, or the nearest to the
    // selected day when it is within a sliver of the visible window.
    val highlighted = SpaceflightMilestones.firstOrNull { it.epochDay == pinned }
        ?: SpaceflightMilestones
            .minByOrNull { abs(it.epochDay - selectedDay) }
            ?.takeIf { abs(it.epochDay - selectedDay) <= maxOf(2f, window.span * 0.012f) }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        state.error?.let { error ->
            item(key = "error") {
                ErrorPanel(
                    error = error,
                    isRetrying = state.isLoading,
                    onRetry = onRetry,
                    fallbackNote = "Showing the history downloaded earlier.",
                )
            }
        }

        item(key = "readout") { Readout(history, selectedDay, today, highlighted) }

        // Material 3: a segmented button for the view, and its own row of single-select
        // filter chips for the era. A pinched custom range simply leaves no chip selected.
        item(key = "view") {
            ToggleRow(
                options = listOf("Total", "By country"),
                selected = if (byCountry) 1 else 0,
                onSelect = { byCountry = it == 1 },
                modifier = Modifier.fillMaxWidth(),
            )
        }

        item(key = "eras") {
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Era.entries.forEach { era ->
                    val target = TimelineMath.clamp(eraWindow(era), bounds)
                    val isSelected = abs(target.start - window.start) < 1f && abs(target.end - window.end) < 1f
                    FilterChip(
                        selected = isSelected,
                        onClick = {
                            animateTo(target)
                            // Keep the readout about something on screen.
                            if (selectedDay.toFloat() !in target) {
                                selectedDay = minOf(today, target.end.toInt())
                                pinned = null
                            }
                        },
                        label = { Text(era.label) },
                        leadingIcon = if (isSelected) {
                            {
                                Icon(
                                    Icons.Rounded.Check,
                                    contentDescription = null,
                                    modifier = Modifier.size(FilterChipDefaults.IconSize),
                                )
                            }
                        } else {
                            null
                        },
                        modifier = Modifier.testTag(TestTags.era(era.label)),
                    )
                }
            }
        }

        item(key = "chart") {
            ChartCard(
                history = history,
                window = window,
                bounds = bounds,
                today = today,
                selectedDay = selectedDay,
                byCountry = byCountry,
                highlighted = highlighted,
                onSelect = {
                    selectedDay = it
                    pinned = null
                },
                onTransform = { focus, zoom, pan ->
                    val zoomed = TimelineMath.zoom(window, focus, zoom, bounds)
                    setWindow(TimelineMath.pan(zoomed, -pan * zoomed.span, bounds))
                },
            )
        }

        item(key = "lists") {
            ToggleRow(
                options = listOf("Milestones", "Countries"),
                selected = if (showCountries) 1 else 0,
                onSelect = { showCountries = it == 1 },
                modifier = Modifier.fillMaxWidth(),
            )
        }

        if (showCountries) {
            item(key = "countries") { CountryBreakdown(history, selectedDay) }
        } else {
            items(SpaceflightMilestones, key = { it.epochDay.toString() + it.shortTitle }) { milestone ->
                MilestoneRow(
                    milestone = milestone,
                    launchNumber = history.totalUpTo(milestone.epochDay),
                    isHighlighted = milestone == highlighted,
                    onClick = {
                        selectedDay = milestone.epochDay
                        pinned = milestone.epochDay
                        if (milestone.epochDay.toFloat() !in window) {
                            animateTo(TimelineMath.centredOn(milestone.epochDay.toFloat(), window.span, bounds))
                        }
                    },
                )
            }
        }

        item(key = "attribution") {
            Text(
                text = "Data: GCAT, Jonathan McDowell (planet4589.org)" +
                    (history.updated?.let { " · updated $it" } ?: "") +
                    " · ${formatCount(history.size)} orbital launch attempts, failures included",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp, bottom = 8.dp),
            )
        }
    }
}

/**
 * Two or more equal-width segmented buttons.
 *
 * Material's row sizes itself to each label's *minimum* width — the longest word — which
 * clipped "By country", and its checkmark appears only on the selected button, so the
 * buttons changed size when the selection moved. Here every button takes an equal share of
 * the widest label's full width, and each label is sized as "checkmark + text" whether or
 * not it is selected, so selecting never resizes anything. What is visible — the text
 * alone, or the checkmark and text together — is always centred in the button.
 */
@Composable
private fun ToggleRow(
    options: List<String>,
    selected: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    SingleChoiceSegmentedButtonRow(modifier.width(IntrinsicSize.Max)) {
        options.forEachIndexed { index, label ->
            SegmentedButton(
                selected = index == selected,
                onClick = { onSelect(index) },
                shape = SegmentedButtonDefaults.itemShape(index, options.size),
                // Tag derived from the label, so an external driver can select a segment
                // by id rather than by the word printed on it.
                modifier = Modifier.weight(1f).testTag(TestTags.toggle(label)),
                // The checkmark is drawn inside the label instead, so it centres with the text.
                icon = {},
            ) {
                Box(contentAlignment = Alignment.Center) {
                    // Invisible: reserves the selected width on every button.
                    ToggleLabel(label, checked = true, modifier = Modifier.alpha(0f))
                    ToggleLabel(label, checked = index == selected)
                }
            }
        }
    }
}

@Composable
private fun ToggleLabel(label: String, checked: Boolean, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier.padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (checked) {
            Icon(
                Icons.Rounded.Check,
                contentDescription = null,
                modifier = Modifier.size(SegmentedButtonDefaults.IconSize),
            )
            Spacer(Modifier.width(8.dp))
        }
        Text(label, maxLines = 1, softWrap = false)
    }
}

private val ReadoutDate: DateTimeFormatter = DateTimeFormatter.ofPattern("d MMM yyyy")

/** The answer to "how many by then?", plus what happened that year and that day. */
@Composable
private fun Readout(history: LaunchHistory, selectedDay: Int, today: Int, highlighted: Milestone?) {
    val date = LocalDate.ofEpochDay(selectedDay.toLong())
    val total = history.totalUpTo(selectedDay)
    val yearStart = date.withDayOfYear(1).toEpochDay().toInt()
    val inYear = history.countBetween(yearStart, minOf(selectedDay, date.withDayOfYear(date.lengthOfYear()).toEpochDay().toInt()))
    val latest = history.latestOnOrBefore(selectedDay)

    GlassCard(contentPadding = PaddingValues(16.dp)) {
        Column(Modifier.semantics(mergeDescendants = true) {}) {
            Text(
                text = if (selectedDay >= today) "ALL ORBITAL LAUNCHES TO DATE" else "ORBITAL LAUNCHES UP TO",
                style = MaterialTheme.typography.labelSmall,
                color = PlasmaCyan,
            )
            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    text = formatCount(total),
                    style = MaterialTheme.typography.displaySmall,
                    fontWeight = FontWeight.Bold,
                    color = PlasmaCyan,
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    text = ReadoutDate.format(date) + if (selectedDay >= today) " (today)" else "",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(bottom = 6.dp),
                )
            }
            // Fixed at one line each, so the card keeps its height while scrubbing.
            Text(
                text = "${formatCount(history.successesUpTo(selectedDay))} reached orbit · " +
                    "${formatCount(inYear)} in ${date.year} so far",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = latest?.let { "Latest: ${it.vehicle}${it.payload?.let { p -> " ($p)" } ?: ""}" }
                    ?: "Before the first orbital launch",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            // Always present, so the readout never changes height under a scrubbing finger:
            // the milestone at this date, or else the next one coming up.
            val next = highlighted == null
            val milestone = highlighted
                ?: SpaceflightMilestones.firstOrNull { it.epochDay > selectedDay }
            Spacer(Modifier.height(8.dp))
            Row(
                Modifier
                    .fillMaxWidth()
                    .background(
                        SparkleYellow.copy(alpha = if (next) 0.05f else 0.12f),
                        RoundedCornerShape(10.dp),
                    )
                    .padding(horizontal = 10.dp, vertical = 8.dp),
            ) {
                Text(
                    if (next) "☆" else "★",
                    color = SparkleYellow.copy(alpha = if (next) 0.6f else 1f),
                    style = MaterialTheme.typography.bodyMedium,
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = when {
                        milestone == null -> "No milestones after this date yet"
                        next -> "Next: ${milestone.shortTitle}, ${ReadoutDate.format(milestone.date)}"
                        else -> "${milestone.shortTitle}, ${ReadoutDate.format(milestone.date)} — ${milestone.headline}"
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (next) {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun ChartCard(
    history: LaunchHistory,
    window: TimelineWindow,
    bounds: TimelineWindow,
    today: Int,
    selectedDay: Int,
    byCountry: Boolean,
    highlighted: Milestone?,
    onSelect: (Int) -> Unit,
    onTransform: (focus: Float, zoom: Float, pan: Float) -> Unit,
) {
    val first = LocalDate.ofEpochDay(maxOf(window.start, history.firstDay.toFloat()).toLong()).year
    val last = LocalDate.ofEpochDay(minOf(window.end, today.toFloat()).toLong()).year
    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.92f),
        ),
    ) {
        Column(Modifier.padding(start = 8.dp, end = 8.dp, top = 12.dp, bottom = 8.dp)) {
            TimelineChart(
                history = history,
                window = window,
                selectedDay = selectedDay,
                byCountry = byCountry,
                milestones = SpaceflightMilestones,
                highlighted = highlighted,
                description = "Cumulative orbital launches from $first to $last" +
                    (if (byCountry) ", stacked by country" else "") +
                    ". ${formatCount(history.totalUpTo(window.end.toInt()))} by the end of the view.",
                onScrub = onSelect,
                onTransform = onTransform,
                modifier = Modifier.fillMaxWidth().height(260.dp).testTag(CHART_TAG),
            )

            if (byCountry) {
                FlowRow(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    LaunchCountry.entries.forEach { country ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(8.dp).background(countryColor(country), CircleShape))
                            Spacer(Modifier.width(4.dp))
                            Text(
                                country.label,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }

            // The accessible way to scrub: a slider over the visible window.
            Slider(
                value = selectedDay.toFloat().coerceIn(window.start, window.end),
                onValueChange = { onSelect(it.roundToInt()) },
                valueRange = window.start..window.end,
                colors = SliderDefaults.colors(thumbColor = PlasmaCyan, activeTrackColor = PlasmaCyan),
                modifier = Modifier
                    .padding(horizontal = 8.dp)
                    .testTag(TestTags.HISTORY_DATE_SLIDER)
                    .semantics {
                        contentDescription = "Date"
                        stateDescription = ReadoutDate.format(LocalDate.ofEpochDay(selectedDay.toLong()))
                    },
            )
            Text(
                text = if (window.span < bounds.span - 1f) {
                    "$first – $last · drag to pick a date, pinch to zoom, two fingers to pan"
                } else {
                    "Drag across the chart to pick a date · pinch to zoom"
                },
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 8.dp),
            )
        }
    }
}

private val MilestoneDate: DateTimeFormatter = DateTimeFormatter.ofPattern("d MMM yyyy")

@Composable
private fun MilestoneRow(
    milestone: Milestone,
    launchNumber: Int,
    isHighlighted: Boolean,
    onClick: () -> Unit,
) {
    Card(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.92f),
        ),
        border = if (isHighlighted) BorderStroke(1.dp, SparkleYellow) else null,
    ) {
        Row(Modifier.padding(14.dp)) {
            Column(Modifier.width(92.dp)) {
                Text(
                    MilestoneDate.format(milestone.date),
                    style = MaterialTheme.typography.labelMedium,
                    color = SparkleYellow,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    "Attempt #${formatCount(launchNumber)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(8.dp).background(countryColor(milestone.country), CircleShape))
                    Spacer(Modifier.width(6.dp))
                    Text(
                        milestone.headline,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    "${milestone.shortTitle} · ${milestone.detail}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/** Launches per country up to the selected day, largest first. */
@Composable
private fun CountryBreakdown(history: LaunchHistory, selectedDay: Int) {
    val counts = history.countsUpTo(selectedDay)
    val total = counts.sum().coerceAtLeast(1)
    val peak = counts.max().coerceAtLeast(1)
    val rows = LaunchCountry.entries.sortedByDescending { counts[it.ordinal] }

    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.92f),
        ),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                "By launching country, up to ${ReadoutDate.format(LocalDate.ofEpochDay(selectedDay.toLong()))}",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            rows.forEach { country ->
                val count = counts[country.ordinal]
                val since = history.firstLaunchDay[country]?.let { LocalDate.ofEpochDay(it.toLong()).year }
                val dim = if (count == 0) 0.4f else 1f
                Column(Modifier.semantics(mergeDescendants = true) {}) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(10.dp).background(countryColor(country).copy(alpha = dim), CircleShape))
                        Spacer(Modifier.width(8.dp))
                        Text(
                            country.label,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = dim),
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            if (count == 0) "—" else "${formatCount(count)} · ${(count * 100f / total).roundToInt()}%",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = dim),
                        )
                    }
                    Spacer(Modifier.height(4.dp))
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(3.dp)),
                    ) {
                        Box(
                            Modifier
                                .fillMaxWidth(count / peak.toFloat())
                                .height(6.dp)
                                .background(countryColor(country), RoundedCornerShape(3.dp)),
                        )
                    }
                    since?.let {
                        Text(
                            "First orbital launch $it",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = dim),
                            modifier = Modifier.padding(top = 2.dp),
                        )
                    }
                }
            }
        }
    }
}

/** One hue per launching country, from the app palette plus three it lacked. */
internal fun countryColor(country: LaunchCountry): Color = when (country) {
    LaunchCountry.UnitedStates -> PlasmaCyan
    LaunchCountry.SovietUnion -> SolarFlare
    LaunchCountry.Russia -> IgnitionAmber
    LaunchCountry.China -> DeepSpaceMagenta
    LaunchCountry.Europe -> NebulaViolet
    LaunchCountry.Japan -> AuroraGreen
    // Lime rather than yellow, which is reserved for milestones.
    LaunchCountry.India -> Color(0xFFB8E986)
    LaunchCountry.NewZealand -> Color(0xFF6C8CFF)
    LaunchCountry.Other -> StarlightMuted
}

internal fun formatCount(value: Int): String = NumberFormat.getIntegerInstance().format(value)
