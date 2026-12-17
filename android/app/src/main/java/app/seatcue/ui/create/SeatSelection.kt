package app.seatcue.ui.create

import app.seatcue.core.match.SeatMatcher
import app.seatcue.core.match.RowZone
import app.seatcue.core.match.rowZone
import app.seatcue.core.model.RowRange
import app.seatcue.core.model.Seat
import app.seatcue.core.model.SeatLayout
import app.seatcue.core.model.SeatPreference
import app.seatcue.core.model.SeatRow
import app.seatcue.ui.components.FormatLogos

/** A shortcut chip's area: replaces the marked seats (with a map) or sets the preference flags (without one). */
sealed interface SeatPreset {
    data object Centre : SeatPreset
    data class Rows(val from: String, val to: String) : SeatPreset
    data class Category(val name: String) : SeatPreset
    data object AnySeat : SeatPreset
}

/**
 * The pure functions behind a drag, a row tap and the shortcut chips (design 5.4.1). Every result is a set of seat ids; a gap
 * (aisle) entry is never part of one. Areas count every seat of the area whatever its booked status (a booked seat may be free tomorrow);
 * wheelchair seats are in the area presets only when [includeAccessible] says so, whereas a drag or a row tap always takes them (the user's own choice).
 */
object SeatSelection {
    /** The rows' fallback range for the Rows chip when the layout offers none to suggest. */
    private val FALLBACK_ROWS = SeatPreset.Rows("G", "K")

    /** Non-gap seats whose row is between those of [a] and [b] (layout order) and whose slot is between theirs, inclusive. */
    fun rect(layout: SeatLayout, a: Seat, b: Seat): Set<String> {
        val ra = rowIndexOf(layout, a)
        val rb = rowIndexOf(layout, b)
        if (ra < 0 || rb < 0) return emptySet()
        val slots = minOf(a.slot, b.slot)..maxOf(a.slot, b.slot)
        val ids = LinkedHashSet<String>()
        for (r in minOf(ra, rb)..maxOf(ra, rb)) for (s in layout.rows[r].seats) if (!s.isGap && s.slot in slots) ids += s.id
        return ids
    }

    /** The row holding [seat]: by its row name, or by membership when the seat's row is a class-qualified one (a row mixing two classes). */
    private fun rowIndexOf(layout: SeatLayout, seat: Seat): Int =
        layout.rows.indexOfFirst { it.name == seat.row }.takeIf { it >= 0 } ?: layout.rows.indexOfFirst { seat in it.seats }

    /** Every non-gap seat of row [rowIndex] (a position in layout order); nothing for an index outside the layout. */
    fun row(layout: SeatLayout, rowIndex: Int): Set<String> =
        layout.rows.getOrNull(rowIndex)?.seats?.filter { !it.isGap }?.mapTo(LinkedHashSet()) { it.id } ?: emptySet()

    /** The seats the matcher's `centre` rule favours (the middle half of each row's seat span), booked or not. */
    fun presetCentre(layout: SeatLayout, includeAccessible: Boolean): Set<String> = areaOfFlags(layout, null, centre = true, category = null, includeAccessible)

    /** All seats of the rows from [from] to [to], resolved by position in the layout (either order); nothing if a bound is not a row. */
    fun presetRows(layout: SeatLayout, from: String, to: String, includeAccessible: Boolean): Set<String> =
        areaOfFlags(layout, RowRange(from, to), centre = false, category = null, includeAccessible)

    /** The area a no-map pick (the preference flags) stands for on [layout]: the matcher's own AND of rows, centre and category text. */
    fun areaOfFlags(layout: SeatLayout, rows: RowRange?, centre: Boolean, category: String?, includeAccessible: Boolean): Set<String> =
        areaOf(layout, SeatPreference(1, false, rows, centre, category, null, true, includeAccessible = includeAccessible))

    /** All seats of the category the legend calls [category]. */
    fun presetCategory(layout: SeatLayout, category: String, includeAccessible: Boolean): Set<String> =
        layout.rows.flatMapTo(LinkedHashSet()) { r ->
            r.seats.filter { !it.isGap && (includeAccessible || !it.accessible) && categoryName(layout, it).equals(category, ignoreCase = true) }.map { it.id }
        }

    /** The area of [p] on [layout]; Any seat is no area. */
    fun area(layout: SeatLayout, p: SeatPreset, includeAccessible: Boolean): Set<String> = when (p) {
        SeatPreset.Centre -> presetCentre(layout, includeAccessible)
        is SeatPreset.Rows -> presetRows(layout, p.from, p.to, includeAccessible)
        is SeatPreset.Category -> presetCategory(layout, p.name, includeAccessible)
        SeatPreset.AnySeat -> emptySet()
    }

    /**
     * The chip a hand-made marked set amounts to when it is not a chip's own area: whole rows next to each other read as "Rows X–Y".
     * Null when [marked] is not exactly those rows.
     */
    fun rowsMarked(layout: SeatLayout, marked: Set<String>, includeAccessible: Boolean): SeatPreset.Rows? {
        if (marked.isEmpty()) return null
        val touched = layout.rows.indices.filter { r -> layout.rows[r].seats.any { !it.isGap && it.id in marked } }
        if (touched.isEmpty()) return null
        val from = layout.rows[touched.first()].name; val to = layout.rows[touched.last()].name
        return SeatPreset.Rows(from, to).takeIf { presetRows(layout, from, to, includeAccessible) == marked }
    }

    /** A category the hall offers: its raw legend [name] and how many seats its preset marks. */
    data class CategoryChip(val name: String, val seats: Int)

    /** The hall's categories in the order its rows first use them (not the legend's), each with the seats its preset marks; none for a "-" or a category with no seats to mark (one made only of wheelchair seats has none while the option is off). */
    fun categoryChips(layout: SeatLayout, includeAccessible: Boolean): List<CategoryChip> {
        val names = layout.rows.flatMap { r -> r.seats.filter { !it.isGap }.map { categoryName(layout, it) } }.distinct()
        return names.filter { it.isNotBlank() && it.trim() != "-" }.map { CategoryChip(it, presetCategory(layout, it, includeAccessible).size) }.filter { it.seats > 0 }
    }

    /** The letters the row range slider can reach: the layout's single-letter rows whose name is that letter (a row renamed "Area · A" is no slider stop: its letter stands for the rows of every class, not for that one), sorted; A to Z without a layout. */
    fun rowLetters(layout: SeatLayout?): List<Char> =
        if (layout == null) ('A'..'Z').toList() else layout.rows.filter { it.label == it.name }.mapNotNull { rowLabel(it)?.singleOrNull() }.distinct().sorted()

    /**
     * Whether [count] of the [marked] seats can ever be next to each other (Together): [count] marked seats in adjacent columns of one row. A
     * marked seat that is booked now counts (it may be released), an aisle or an unmarked seat between two seats breaks the group.
     */
    fun canSitTogether(layout: SeatLayout, marked: Set<String>, count: Int): Boolean {
        if (marked.isEmpty()) return false
        return layout.rows.any { row ->
            var run = 0
            var best = 0
            for (seat in row.seats) {
                run = if (!seat.isGap && seat.id in marked) run + 1 else 0
                if (run > best) best = run
            }
            best >= count
        }
    }

    /** Seat ids in reading order: by row letters, then by seat number (G2 before G10). */
    val readingOrder: Comparator<String> = compareBy({ it.takeWhile { c -> !c.isDigit() } }, { it.dropWhile { c -> !c.isDigit() }.toIntOrNull() ?: 0 })

    fun sortedIds(ids: Collection<String>): List<String> = ids.sortedWith(readingOrder)

    /** True when every marked seat is needed (N covers the whole set): such an alert is about those exact seats, not an area. */
    fun isExact(marked: Set<String>, count: Int) = marked.size <= count

    /** "any 2 of 14 marked": the seats an area alert needs, as Home and Match say it (Review adds " seats" and ", together"). */
    fun areaPhrase(count: Int, marked: Int) = "any $count of $marked marked"

    /** The label a row carries on the map: its letter ([SeatRow.label], not the unique name), or null for a spacer row. */
    fun rowLabel(row: SeatRow): String? = row.label.trim().takeIf { it.isNotEmpty() && it != "-" }

    /** The labels of every row that has one, in layout order. */
    fun rowLabels(layout: SeatLayout): List<String> = layout.rows.mapNotNull(::rowLabel)

    /**
     * The chips for [layout], in the mock's order: Centre, Rows X–Y, one per category that has seats, Any seat. Without a map
     * (null) the categories are not known, so only Centre, Rows and Any seat. The Rows chip suggests the middle rows.
     */
    fun chips(layout: SeatLayout?): List<SeatPreset> = buildList {
        add(SeatPreset.Centre)
        add(suggestedRows(layout))
        if (layout != null) categoryChips(layout, includeAccessible = true).forEach { add(SeatPreset.Category(it.name)) }
        add(SeatPreset.AnySeat)
    }

    /** The rows the Rows chip proposes before the user picks any: the layout's middle third, or the mock's G–K without a layout. */
    fun suggestedRows(layout: SeatLayout?): SeatPreset.Rows {
        val middle = layout?.rows?.filter { rowLabel(it) != null && it.label == it.name && rowZone(layout, it.name) == RowZone.MIDDLE }.orEmpty()
        return if (middle.isEmpty()) FALLBACK_ROWS else SeatPreset.Rows(middle.first().name, middle.last().name)
    }

    private val LETTERS = Regex("[A-Za-z]+")
    private val CATEGORY_ACRONYMS = setOf("VIP", "VVIP")

    /**
     * A category name for a chip, the way screen names are shown: words in capitals become title case ("DIRECTOR CHOICE" -> "Director Choice",
     * "NON-RECLINER" -> "Non-Recliner"), known format acronyms keep their form, and two-letter codes (RE, CC) and VIP stay. Matching and
     * presets always use the raw name.
     */
    fun categoryLabel(name: String): String = LETTERS.replace(name.trim()) { m ->
        val w = m.value
        when {
            FormatLogos.forFormat(w) != null -> FormatLogos.displayName(w)
            w.length > 2 && w !in CATEGORY_ACRONYMS && w.all { it.isUpperCase() } -> w.lowercase().replaceFirstChar { it.uppercase() }
            else -> w
        }
    }

    /** The chip text: "Centre", "Rows G–K" ("Row G" for one), the category's name in display case, "Any seat". */
    fun label(p: SeatPreset): String = when (p) {
        SeatPreset.Centre -> "Centre"
        is SeatPreset.Rows -> if (p.from == p.to) "Row ${p.from}" else "Rows ${p.from}–${p.to}"
        is SeatPreset.Category -> categoryLabel(p.name)
        SeatPreset.AnySeat -> "Any seat"
    }

    /**
     * The matcher's own geometry (centre, rows) applied to a copy of [layout] in which every seat is free, so booked seats count too; wheelchair seats
     * stay wheelchair seats, so the matcher's own `includeAccessible` rule decides about them.
     */
    private fun areaOf(layout: SeatLayout, pref: SeatPreference): Set<String> {
        val allFree = layout.copy(rows = layout.rows.map { r -> r.copy(seats = r.seats.map { if (it.isGap || it.accessible) it else it.copy(status = '1') }) })
        return SeatMatcher.candidates(allFree, pref).mapTo(LinkedHashSet()) { it.id }
    }

    private fun categoryName(layout: SeatLayout, seat: Seat) = layout.categoryNames[seat.category] ?: seat.category
}
