package com.example.spacenewslaunchertracker.ui

/**
 * Test tags for the nodes an external driver needs to address.
 *
 * These exist for UiAutomator, not for Compose's own test rule -- `onNodeWithText` is
 * perfectly good in-process. The problem they solve is outside the app: a Compose UI is a
 * single [android.view.View], so UiAutomator sees only the accessibility semantics tree,
 * and in that tree `resource-id` is empty on every node unless the app opts in with
 * `testTagsAsResourceId` (see `MainActivity`). Without an id, a selector has to match
 * visible text -- which breaks whenever the copy changes, and cannot address a node that
 * has no text at all.
 *
 * That last case is the real reason for this file. Every clickable node in this app --
 * each bottom-navigation item, the maps link, the explain button -- carries an empty
 * `text` and an empty `content-desc`, because Compose puts the label on a child and marks
 * the parent clickable. Dumped from the Launches screen, all six clickable nodes were
 * indistinguishable from one another except by their bounds.
 *
 * Tags are kebab-case and prefixed by area, so they read as a namespace in a dump.
 * [com.example.spacenewslaunchertracker.ui.history.CHART_TAG] predates this file and stays
 * where its instrumentation test imports it from.
 */
object TestTags {
    /** The header's screen title: which tab is showing, without matching its wording. */
    const val HEADER_TITLE = "app-header-title"

    /**
     * Bottom-navigation items. Clickable, and with nothing else to select them by.
     * The suffix matches the lowercased `Tab` entry name, so the tag is derived rather
     * than looked up.
     */
    const val NAV_PREFIX = "nav-"

    /**
     * Roots of each tab's content, set once the screen has something real to show.
     * These replace the "wait for a string only this screen displays" markers an external
     * script would otherwise need: the Launch History header, for instance, is drawn while
     * the 5 MB launch log is still parsing, so waiting on it catches the spinner.
     */
    const val TAB_LAUNCHES = "tab-launches"
    const val TAB_NEWS = "tab-news"
    const val TAB_HISTORY = "tab-history"
    const val TAB_SETTINGS = "tab-settings"

    /** The next-launch hero card, and the countdown ring inside it. */
    const val LAUNCH_HERO = "launch-hero"
    const val LAUNCH_HERO_RING = "launch-hero-ring"

    /** Every launch card in the list; expect more than one. */
    const val LAUNCH_CARD = "launch-card"

    /** A launch card's two actions. Both are clickable with an empty label. */
    const val LAUNCH_MAPS_LINK = "launch-maps-link"
    const val LAUNCH_EXPLAIN_BUTTON = "launch-explain-button"

    /** The History chart's date scrubber. */
    const val HISTORY_DATE_SLIDER = "history-date-slider"

    /** Settings controls, all of which label themselves through a sibling, not a child. */
    const val SETTINGS_LAUNCH_COUNT = "settings-launch-count"
    const val SETTINGS_NEWS_COUNT = "settings-news-count"
    const val SETTINGS_LIVE_COUNTDOWN = "settings-live-countdown"
    const val SETTINGS_REFRESH_NOW = "settings-refresh-now"

    /**
     * Tags for the controls whose set is data-driven -- the segmented toggles and the era
     * chips. Derived from the visible label so a new option cannot be added without also
     * getting a tag, which a hand-maintained constant per option does not guarantee.
     */
    fun toggle(label: String): String = "toggle-" + label.slug()

    fun era(label: String): String = "era-" + label.slug()

    /** "Last 10 years" -> "last-10-years". */
    private fun String.slug(): String =
        lowercase().replace(NON_ALPHANUMERIC, "-").trim('-')

    private val NON_ALPHANUMERIC = Regex("[^a-z0-9]+")
}
