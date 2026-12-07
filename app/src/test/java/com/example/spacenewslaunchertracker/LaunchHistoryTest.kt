package com.example.spacenewslaunchertracker

import com.example.spacenewslaunchertracker.data.AppError
import com.example.spacenewslaunchertracker.data.ErrorKind
import com.example.spacenewslaunchertracker.data.GcatParser
import com.example.spacenewslaunchertracker.data.LaunchCountry
import com.example.spacenewslaunchertracker.data.MalformedDataException
import com.example.spacenewslaunchertracker.data.SpaceflightMilestones
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/**
 * GCAT's launch log, parsed from rows copied out of the real file, and the counting the
 * History chart relies on.
 */
class LaunchHistoryTest {

    private val header = listOf(
        "Launch_Tag", "Launch_Date", "Piece", "Type", "Name", "PLName", "JCAT", "SatOwner",
        "SatState", "LV_Type", "Flight_ID", "Platform", "Launch_Site", "Launch_Pad",
        "Ascent_Site", "Ascent_Pad", "Agency", "LVState", "Launch_Code", "LTCite",
    ).joinToString("\t", prefix = "#")

    private fun row(tag: String, date: String, type: String, name: String, vehicle: String, state: String, code: String) =
        listOf(
            "$tag  ", date, "$tag 1", type.padEnd(12), name, "-", "S00001    ", "-", state, vehicle,
            "-", "-", "SITE", "PAD", "-", "-", "AGENCY", state, code.padEnd(4), "Cite",
        ).joinToString("\t")

    private val sample = listOf(
        header,
        "# Updated 2026 Dec  6 1018:48",
        row("1957 ALP", "1957 Oct  4 1928:34", "P", "1-y ISZ", "Sputnik 8K71PS", "SU", "OS"),
        // A rocket body of the same launch: must not count twice.
        row("1957 ALP", "1957 Oct  4 1928:34", "R1", "8K71PS-1", "Sputnik 8K71PS", "SU", "OS"),
        row("1958-F01", "1957 Dec  6 1644", "P", "Vanguard TV-3", "Vanguard", "US", "OF"),
        row("1958 ALP", "1958 Feb  1 0347?", "P", "Explorer I", "Jupiter C", "US", "OS"),
        row("1965-101", "1965 Nov 26 1447", "P", "Asterix", "Diamant A", "F", "OS"),
        row("2019-029", "2019 May 24 0230", "P", "Starlink 31", "Falcon 9", "US", "OS"),
        row("2018-ELV", "2018 Nov 11 0350", "R1", "Electron Stage 2", "Electron", "NZ", "OS"),
        row("BAD", "sometime", "P", "Nope", "Nope", "US", "OS"),
        "",
    )

    private val history = GcatParser.parse(sample.asSequence())

    private fun day(y: Int, m: Int, d: Int) = LocalDate.of(y, m, d).toEpochDay().toInt()

    @Test
    fun `one launch per tag, oldest first, with malformed rows skipped`() {
        assertEquals(6, history.size)
        assertEquals(day(1957, 10, 4), history.firstDay)
        assertEquals(day(2019, 5, 24), history.lastDay)
        assertEquals("2026 Dec 6", history.updated)
        // Input order is not date order (the Electron row comes last); the history sorts.
        assertEquals(LaunchCountry.NewZealand, history.launches[4].country)
    }

    @Test
    fun `rows carry country, outcome, vehicle and payload`() {
        val sputnik = history.launches.first()
        assertEquals(LaunchCountry.SovietUnion, sputnik.country)
        assertTrue(sputnik.succeeded)
        assertEquals("Sputnik 8K71PS", sputnik.vehicle)
        assertEquals("1-y ISZ", sputnik.payload)

        val vanguard = history.launches[1]
        assertFalse("OF is an orbital failure", vanguard.succeeded)
        assertEquals(LaunchCountry.UnitedStates, vanguard.country)

        assertEquals(LaunchCountry.Europe, history.launches[3].country)
        assertNull("a rocket body is not a payload name", history.launches[4].payload)
    }

    @Test
    fun `totals count launches on or before a day`() {
        assertEquals(0, history.totalUpTo(day(1957, 10, 3)))
        assertEquals(1, history.totalUpTo(day(1957, 10, 4)))
        assertEquals(3, history.totalUpTo(day(1958, 2, 1)))
        assertEquals(6, history.totalUpTo(day(2030, 1, 1)))
        assertEquals(2, history.countBetween(day(1957, 12, 1), day(1958, 12, 31)))
        assertEquals(0, history.countBetween(day(1958, 12, 31), day(1957, 12, 1)))
        // Vanguard TV-3 failed, so it counts as an attempt but did not reach orbit.
        assertEquals(2, history.successesUpTo(day(1958, 2, 1)))
        assertEquals(5, history.successesUpTo(day(2030, 1, 1)))
    }

    @Test
    fun `per-country counts add up to the total`() {
        val counts = history.countsUpTo(day(2030, 1, 1))
        assertEquals(history.size, counts.sum())
        assertEquals(3, counts[LaunchCountry.UnitedStates.ordinal])
        assertEquals(1, history.countUpTo(day(1960, 1, 1), LaunchCountry.SovietUnion))
        assertEquals(0, history.countUpTo(day(1960, 1, 1), LaunchCountry.Europe))
        assertEquals(day(1965, 11, 26), history.firstLaunchDay[LaunchCountry.Europe])
    }

    @Test
    fun `the latest launch before a day is the readout's context`() {
        assertEquals("Jupiter C", history.latestOnOrBefore(day(1960, 1, 1))?.vehicle)
        assertNull(history.latestOnOrBefore(day(1950, 1, 1)))
    }

    @Test
    fun `dates tolerate missing times and uncertainty marks`() {
        assertEquals(day(1942, 10, 21), GcatParser.parseDay("1942 Oct 21"))
        assertEquals(day(1958, 2, 1), GcatParser.parseDay("1958 Feb  1 0347?"))
        assertEquals(day(1957, 10, 4), GcatParser.parseDay("1957 Oct  4 1928:34"))
        assertNull(GcatParser.parseDay("1957 Foo 4"))
        assertNull(GcatParser.parseDay("1957 Feb 30"))
        assertNull(GcatParser.parseDay(null))
    }

    @Test(expected = MalformedDataException::class)
    fun `a file without the expected header is rejected`() {
        GcatParser.parse(sequenceOf("<html>Not found</html>"))
    }

    @Test
    fun `an unreadable file is reported as bad data, not offline`() {
        val error = AppError.from(MalformedDataException("no header"), "GCAT", "https://example.com")
        assertEquals(ErrorKind.BadData, error.kind)
        assertFalse(error.canRetry)
    }

    @Test
    fun `gcat state codes group into countries`() {
        assertEquals(LaunchCountry.SovietUnion, LaunchCountry.fromGcatState("SU"))
        assertEquals(LaunchCountry.Russia, LaunchCountry.fromGcatState("RU"))
        assertEquals(LaunchCountry.Europe, LaunchCountry.fromGcatState("I-ESA"))
        assertEquals(LaunchCountry.Other, LaunchCountry.fromGcatState("IR"))
    }

    @Test
    fun `milestones are in date order and unique`() {
        val days = SpaceflightMilestones.map { it.epochDay }
        assertEquals(days.sorted(), days)
        assertEquals(days.size, SpaceflightMilestones.map { it.shortTitle }.toSet().size)
        assertEquals(LocalDate.of(1957, 10, 4), SpaceflightMilestones.first().date)
    }
}
