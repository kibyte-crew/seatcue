package app.seatcue.core.match

data class FormatChip(val label: String, val venueCodes: Set<String>)

object FormatChips {
    private val SPACES = Regex("\\s+")
    private val DIMENSION = Regex("\\s+[23]D$", RegexOption.IGNORE_CASE)

    private fun norm(s: String) = s.trim().lowercase().replace(SPACES, " ")

    /**
     * An edition format reduced to its format name: a trailing " 2D"/" 3D" is removed ("DOLBY CINEMA 2D" ->
     * "DOLBY CINEMA", "MS INFVSN 4DX 3D" -> "MS INFVSN 4DX"); bare "2D"/"3D" give null. Names without a dimension
     * suffix ("HDR By Barco", "EPIQ", "4DX") are returned unchanged, whitespace collapsed.
     */
    fun editionBase(f: String): String? {
        val t = f.trim().replace(SPACES, " ")
        if (t.equals("2D", true) || t.equals("3D", true)) return null
        return t.replace(DIMENSION, "").trim().ifEmpty { null }
    }

    /**
     * One chip per distinct format over the selected theatres, de-duplicated by normalized text (case and
     * whitespace ignored). When one format's text contains another's, the shorter one is kept and the venue sets
     * are merged. Sorted by number of theatres (most first), then label.
     */
    fun build(perTheatre: Map<String, Set<String>>): List<FormatChip> {
        val labels = HashMap<String, String>()   // normalized -> display label
        val venues = HashMap<String, MutableSet<String>>()
        for ((code, formats) in perTheatre) for (f in formats) {
            val n = norm(f)
            if (n.isEmpty()) continue
            labels.putIfAbsent(n, f.trim().replace(SPACES, " "))
            venues.getOrPut(n) { HashSet() } += code
        }
        val kept = LinkedHashMap<String, MutableSet<String>>()
        for (n in venues.keys.sortedBy { it.length }) {
            val host = kept.keys.firstOrNull { n.contains(it) } ?: n
            kept.getOrPut(host) { HashSet() } += venues.getValue(n)
        }
        return kept.map { (n, v) -> FormatChip(labels.getValue(n), v) }
            .sortedWith(compareByDescending<FormatChip> { it.venueCodes.size }.thenBy { it.label })
    }
}
