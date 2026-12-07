package com.example.spacenewslaunchertracker.data

import java.time.LocalDate

/**
 * Reads GCAT's orbital launch log (`derived/launchlog.tsv`, Jonathan McDowell's General
 * Catalog of Artificial Space Objects).
 *
 * The file is tab-separated with space-padded columns, has one row per *object* launched
 * (payloads and rocket bodies), and starts with a `#`-prefixed header and a
 * `# Updated 2026 Dec  6 1018:48` line. Rows of the same launch share a `Launch_Tag` and are
 * adjacent; one launch becomes one [HistoricLaunch].
 *
 * Parsing is line by line so the 5 MB download is never held as one string, and a single
 * malformed row is skipped rather than failing the whole history. The file as a whole is
 * rejected only when its header is not the one this parser understands.
 */
object GcatParser {

    private const val COL_TAG = "Launch_Tag"
    private const val COL_DATE = "Launch_Date"
    private const val COL_TYPE = "Type"
    private const val COL_NAME = "Name"
    private const val COL_VEHICLE = "LV_Type"
    private const val COL_STATE = "LVState"
    private const val COL_CODE = "Launch_Code"

    private val MONTHS = listOf(
        "jan", "feb", "mar", "apr", "may", "jun", "jul", "aug", "sep", "oct", "nov", "dec",
    )

    fun parse(lines: Sequence<String>): LaunchHistory {
        var columns: Map<String, Int>? = null
        var updated: String? = null
        val launches = ArrayList<HistoricLaunch>(8_000)
        var lastTag: String? = null
        val seenTags = HashSet<String>(8_000)

        for (raw in lines) {
            if (raw.isBlank()) continue
            if (raw.startsWith("#")) {
                val text = raw.removePrefix("#")
                when {
                    columns == null && text.startsWith(COL_TAG) ->
                        columns = text.split('\t').withIndex().associate { (i, name) -> name.trim() to i }
                    text.trimStart().startsWith("Updated") ->
                        updated = text.trimStart().removePrefix("Updated").trim()
                            .split(Regex("\\s+")).take(3).joinToString(" ")
                }
                continue
            }
            val header = columns ?: throw MalformedDataException("GCAT launch log has no header row")
            val fields = raw.split('\t')
            val tag = fields.at(header, COL_TAG) ?: continue
            if (tag == lastTag || !seenTags.add(tag)) continue
            lastTag = tag

            val day = parseDay(fields.at(header, COL_DATE)) ?: continue
            val code = fields.at(header, COL_CODE).orEmpty()
            launches += HistoricLaunch(
                epochDay = day,
                country = LaunchCountry.fromGcatState(fields.at(header, COL_STATE).orEmpty()),
                // `OS`, `OF`, `DS`…: the second letter is the outcome, S for success.
                succeeded = code.getOrNull(1)?.uppercaseChar() != 'F',
                vehicle = fields.at(header, COL_VEHICLE).orEmpty().ifBlank { "Unknown vehicle" },
                payload = fields.at(header, COL_NAME)
                    ?.takeIf { fields.at(header, COL_TYPE)?.startsWith("P") == true },
            )
        }

        if (columns == null) throw MalformedDataException("GCAT launch log has no header row")
        for (required in listOf(COL_TAG, COL_DATE, COL_STATE, COL_CODE)) {
            if (required !in columns!!) {
                throw MalformedDataException("GCAT launch log is missing the $required column")
            }
        }
        if (launches.isEmpty()) throw MalformedDataException("GCAT launch log contains no launches")
        return LaunchHistory(launches, updated)
    }

    /**
     * `1957 Oct  4 1928:34`, `1958 Feb  1 0347?`, `1942 Oct 21` — only the day matters here.
     * GCAT marks uncertain fields with `?`, which is ignored.
     */
    internal fun parseDay(raw: String?): Int? {
        val parts = raw?.replace("?", "")?.trim()?.split(Regex("\\s+")) ?: return null
        if (parts.size < 3) return null
        val year = parts[0].toIntOrNull() ?: return null
        val month = MONTHS.indexOf(parts[1].take(3).lowercase()) + 1
        val day = parts[2].toIntOrNull() ?: return null
        if (month == 0) return null
        return runCatching { LocalDate.of(year, month, day).toEpochDay().toInt() }.getOrNull()
    }

    private fun List<String>.at(columns: Map<String, Int>, name: String): String? =
        columns[name]?.let { getOrNull(it) }?.trim()?.takeIf { it.isNotEmpty() && it != "-" }
}

/** A response that arrived but could not be read; reported as `ErrorKind.BadData`. */
class MalformedDataException(message: String) : Exception(message)
