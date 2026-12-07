package com.example.spacenewslaunchertracker.data

import java.time.LocalDate

/**
 * The launching state of an orbital launch, grouped the way histories of spaceflight
 * usually are.
 *
 * Soviet and Russian launches stay separate — the split at the end of 1991 is one of the
 * most visible features of the chart — and Europe gathers France, ESA, ELDO, Italy, the UK
 * and Germany, whose launches are too few to read individually. Order is the stacking order
 * of the by-country chart, largest historical total first.
 */
enum class LaunchCountry(val label: String) {
    UnitedStates("United States"),
    SovietUnion("Soviet Union"),
    Russia("Russia"),
    China("China"),
    Europe("Europe"),
    Japan("Japan"),
    India("India"),
    NewZealand("New Zealand"),
    Other("Other"),
    ;

    companion object {
        /** Maps GCAT's `LVState` code (the launch vehicle's state) to a group. */
        fun fromGcatState(code: String): LaunchCountry = when (code.trim().uppercase()) {
            "US" -> UnitedStates
            "SU" -> SovietUnion
            "RU" -> Russia
            "CN" -> China
            "F", "I-ESA", "I-ELDO", "I", "UK", "D" -> Europe
            "J" -> Japan
            "IN" -> India
            "NZ" -> NewZealand
            else -> Other
        }
    }
}

/** One orbital launch attempt, as much of it as the History tab needs. */
data class HistoricLaunch(
    /** Days since 1970-01-01 (UTC). */
    val epochDay: Int,
    val country: LaunchCountry,
    val succeeded: Boolean,
    val vehicle: String,
    /** The first payload's name, when GCAT lists one. */
    val payload: String?,
)

/**
 * Every orbital launch since Sputnik, indexed for the questions the chart asks at every
 * frame: "how many launches up to this day?" overall and per country.
 *
 * Both answers are a binary search plus an array read, so the chart can evaluate them for
 * every pixel column of the visible window on every frame of a pinch — no pre-binned series
 * that would go coarse when zoomed in.
 */
class LaunchHistory(
    launches: List<HistoricLaunch>,
    /** When GCAT says it last updated the file, as it prints it (`2026 Dec  6`). */
    val updated: String? = null,
) {
    /** Sorted by day, oldest first. */
    val launches: List<HistoricLaunch> = launches.sortedBy { it.epochDay }

    private val days: IntArray = IntArray(this.launches.size) { this.launches[it].epochDay }

    /** `prefix[i * C + c]`: launches by country `c` among the first `i` launches. */
    private val countryCount = LaunchCountry.entries.size
    private val prefix: IntArray = IntArray((this.launches.size + 1) * countryCount).also { table ->
        this.launches.forEachIndexed { index, launch ->
            val from = index * countryCount
            val to = from + countryCount
            for (c in 0 until countryCount) table[to + c] = table[from + c]
            table[to + launch.country.ordinal] += 1
        }
    }

    /** `successes[i]`: launches that reached orbit among the first `i`. */
    private val successes: IntArray = IntArray(this.launches.size + 1).also { table ->
        this.launches.forEachIndexed { i, launch -> table[i + 1] = table[i] + if (launch.succeeded) 1 else 0 }
    }

    val size: Int get() = launches.size

    val firstDay: Int get() = days.firstOrNull() ?: 0
    val lastDay: Int get() = days.lastOrNull() ?: 0

    /** Launches on or before [epochDay]. */
    fun totalUpTo(epochDay: Int): Int = upperBound(epochDay)

    /** Launches on or before [epochDay] that reached orbit; the rest are failures. */
    fun successesUpTo(epochDay: Int): Int = successes[upperBound(epochDay)]

    /** Launches on or before [epochDay] by [country]. */
    fun countUpTo(epochDay: Int, country: LaunchCountry): Int =
        prefix[upperBound(epochDay) * countryCount + country.ordinal]

    /** Launches on or before [epochDay], per country, indexed by `LaunchCountry.ordinal`. */
    fun countsUpTo(epochDay: Int): IntArray {
        val base = upperBound(epochDay) * countryCount
        return IntArray(countryCount) { prefix[base + it] }
    }

    /** Launches from [fromDay] through [toDay], both inclusive. */
    fun countBetween(fromDay: Int, toDay: Int): Int =
        if (toDay < fromDay) 0 else totalUpTo(toDay) - totalUpTo(fromDay - 1)

    /** The most recent launch on or before [epochDay], for the chart's readout. */
    fun latestOnOrBefore(epochDay: Int): HistoricLaunch? =
        upperBound(epochDay).takeIf { it > 0 }?.let { launches[it - 1] }

    /** Each country's first orbital launch day, for the countries list. */
    val firstLaunchDay: Map<LaunchCountry, Int> by lazy {
        buildMap { launches.forEach { if (it.country !in this) put(it.country, it.epochDay) } }
    }

    /** Index of the first launch after [epochDay] — the number of launches on or before it. */
    private fun upperBound(epochDay: Int): Int {
        var low = 0
        var high = days.size
        while (low < high) {
            val mid = (low + high) ushr 1
            if (days[mid] <= epochDay) low = mid + 1 else high = mid
        }
        return low
    }
}

/** Loading state for the History tab, which holds one dataset rather than a list. */
data class HistoryState(
    val history: LaunchHistory? = null,
    val isLoading: Boolean = false,
    val error: AppError? = null,
)

/** A moment worth marking on the timeline. */
data class Milestone(
    val date: LocalDate,
    /** Fits on the chart: "Apollo 11". */
    val shortTitle: String,
    /** One line for the list: "First crewed Moon landing". */
    val headline: String,
    /** A sentence of context. */
    val detail: String,
    val country: LaunchCountry,
) {
    val epochDay: Int get() = date.toEpochDay().toInt()
}

/**
 * The milestones of orbital spaceflight, by launch date (UTC).
 *
 * Curated rather than derived: GCAT records what flew, not what mattered. Every entry is a
 * launch, so each one sits exactly on a step of the cumulative curve.
 */
val SpaceflightMilestones: List<Milestone> = listOf(
    Milestone(LocalDate.of(1957, 10, 4), "Sputnik 1", "First artificial satellite",
        "A 58 cm sphere whose radio beeps were heard around the world, and which began the Space Age.",
        LaunchCountry.SovietUnion),
    Milestone(LocalDate.of(1957, 11, 3), "Sputnik 2", "First animal in orbit",
        "Carried the dog Laika, showing that a living creature could survive launch and weightlessness.",
        LaunchCountry.SovietUnion),
    Milestone(LocalDate.of(1958, 2, 1), "Explorer 1", "First American satellite",
        "Its cosmic-ray detector discovered the Van Allen radiation belts.",
        LaunchCountry.UnitedStates),
    Milestone(LocalDate.of(1959, 1, 2), "Luna 1", "First spacecraft to leave Earth's gravity",
        "Aimed at the Moon, it missed and became the first object in orbit around the Sun.",
        LaunchCountry.SovietUnion),
    Milestone(LocalDate.of(1961, 4, 12), "Gagarin", "First human in space",
        "Yuri Gagarin made one orbit of the Earth in Vostok 1, in 108 minutes.",
        LaunchCountry.SovietUnion),
    Milestone(LocalDate.of(1962, 2, 20), "Glenn", "First American in orbit",
        "John Glenn circled the Earth three times in Friendship 7.",
        LaunchCountry.UnitedStates),
    Milestone(LocalDate.of(1963, 6, 16), "Tereshkova", "First woman in space",
        "Valentina Tereshkova spent almost three days in orbit aboard Vostok 6.",
        LaunchCountry.SovietUnion),
    Milestone(LocalDate.of(1965, 3, 18), "Leonov", "First spacewalk",
        "Alexei Leonov left Voskhod 2 for twelve minutes on a tether.",
        LaunchCountry.SovietUnion),
    Milestone(LocalDate.of(1965, 11, 26), "Astérix", "France reaches orbit",
        "France became the third country to launch its own satellite, on a Diamant rocket.",
        LaunchCountry.Europe),
    Milestone(LocalDate.of(1968, 12, 21), "Apollo 8", "First crew to orbit the Moon",
        "Borman, Lovell and Anders circled the Moon ten times and photographed Earthrise.",
        LaunchCountry.UnitedStates),
    Milestone(LocalDate.of(1969, 7, 16), "Apollo 11", "First crewed Moon landing",
        "Neil Armstrong and Buzz Aldrin walked on the Moon on 20 July 1969.",
        LaunchCountry.UnitedStates),
    Milestone(LocalDate.of(1970, 2, 11), "Ohsumi", "Japan reaches orbit",
        "Japan's first satellite, launched on a Lambda-4S rocket.",
        LaunchCountry.Japan),
    Milestone(LocalDate.of(1970, 4, 24), "Dong Fang Hong 1", "China reaches orbit",
        "China's first satellite broadcast the song \"The East Is Red\" from orbit.",
        LaunchCountry.China),
    Milestone(LocalDate.of(1971, 4, 19), "Salyut 1", "First space station",
        "The first crewed orbital station; its first resident crew stayed 23 days.",
        LaunchCountry.SovietUnion),
    Milestone(LocalDate.of(1977, 9, 5), "Voyager 1", "Now in interstellar space",
        "Flew past Jupiter and Saturn, and crossed into interstellar space in 2012.",
        LaunchCountry.UnitedStates),
    Milestone(LocalDate.of(1980, 7, 18), "Rohini", "India reaches orbit",
        "India's SLV-3 rocket put the Rohini satellite into orbit.",
        LaunchCountry.India),
    Milestone(LocalDate.of(1981, 4, 12), "STS-1", "First Space Shuttle flight",
        "Columbia flew the first mission of the reusable Space Shuttle, twenty years to the day after Gagarin.",
        LaunchCountry.UnitedStates),
    Milestone(LocalDate.of(1986, 2, 19), "Mir", "Mir space station begins",
        "The core module of Mir, the first modular space station, which was occupied for almost ten years.",
        LaunchCountry.SovietUnion),
    Milestone(LocalDate.of(1990, 4, 24), "Hubble", "Hubble Space Telescope",
        "Launched on Discovery, it has been observing the universe for more than three decades.",
        LaunchCountry.UnitedStates),
    Milestone(LocalDate.of(1998, 11, 20), "ISS", "First ISS module",
        "Zarya began the International Space Station, continuously crewed since November 2000.",
        LaunchCountry.Russia),
    Milestone(LocalDate.of(2003, 10, 15), "Shenzhou 5", "China's first astronaut",
        "Yang Liwei made China the third country to fly a human on its own rocket.",
        LaunchCountry.China),
    Milestone(LocalDate.of(2015, 12, 22), "F9 landing", "First orbital booster landing",
        "A Falcon 9 first stage landed back at Cape Canaveral after launching eleven satellites.",
        LaunchCountry.UnitedStates),
    Milestone(LocalDate.of(2019, 5, 24), "Starlink", "First Starlink batch",
        "Sixty satellites on one Falcon 9 — the start of the megaconstellation era.",
        LaunchCountry.UnitedStates),
    Milestone(LocalDate.of(2020, 5, 30), "Crew Dragon", "First commercial crewed orbital flight",
        "Demo-2 carried Bob Behnken and Doug Hurley to the ISS on a privately built spacecraft.",
        LaunchCountry.UnitedStates),
    Milestone(LocalDate.of(2021, 12, 25), "JWST", "James Webb Space Telescope",
        "Launched on Ariane 5 to the Sun–Earth L2 point, 1.5 million km from Earth.",
        LaunchCountry.Europe),
    Milestone(LocalDate.of(2022, 11, 16), "Artemis I", "Return to the Moon begins",
        "The first flight of NASA's Space Launch System sent an uncrewed Orion around the Moon.",
        LaunchCountry.UnitedStates),
)
