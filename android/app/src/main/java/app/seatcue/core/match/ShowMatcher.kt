package app.seatcue.core.match

import app.seatcue.core.model.AlertSpec
import app.seatcue.core.model.Show

object ShowMatcher {
    private val NON_WORD = Regex("[^\\p{L}\\p{N}]+")
    private val SPACES = Regex("\\s+")

    /** Lowercased words (letters and digits) joined by single spaces. */
    fun normalizeTitle(s: String): String =
        s.lowercase().split(NON_WORD).filter { it.isNotEmpty() }.joinToString(" ")

    private fun normalizeSpaces(s: String) = s.lowercase().replace(SPACES, " ").trim()

    fun matches(show: Show, spec: AlertSpec): Boolean {
        if (!normalizeTitle(show.title).contains(normalizeTitle(spec.movieQuery))) return false
        if (spec.format != null && !normalizeSpaces(show.attributes).contains(normalizeSpaces(spec.format))) return false
        if (spec.languages.isNotEmpty() && spec.languages.none { it.equals(show.language, ignoreCase = true) }) return false
        val t = show.startsAt.toLocalTime()
        val from = spec.window.from
        val to = spec.window.to
        return (from == null || t >= from) && (to == null || t < to)
    }
}
