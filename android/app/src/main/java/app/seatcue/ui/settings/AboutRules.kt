package app.seatcue.ui.settings

private val KEEPS_OWN_LINE = Regex("""^(\s+\S|[-*•]\s|\d+[.)]\s|Copyright\b)""")

/**
 * Joins the hard line breaks of a licence text into paragraphs for display; wording is untouched.
 * Blank lines separate paragraphs. A line that is indented, a list item or a Copyright line keeps its own line.
 */
internal fun reflowLicence(text: String): String =
    text.replace("\r\n", "\n").split(Regex("\n\\s*\n")).joinToString("\n\n") { paragraph ->
        val out = mutableListOf<String>()
        for (raw in paragraph.lines()) {
            val line = raw.trimEnd()
            if (line.isBlank()) continue
            if (out.isEmpty() || KEEPS_OWN_LINE.containsMatchIn(line)) out += line
            else out[out.lastIndex] = out.last() + " " + line.trim()
        }
        out.joinToString("\n")
    }
