package app.seatcue.core.match

import app.seatcue.core.model.RowRange
import app.seatcue.core.model.Seat
import app.seatcue.core.model.SeatLayout
import app.seatcue.core.model.SeatPreference
import app.seatcue.core.model.SeatRow
import kotlin.math.abs

/** Where a row sits relative to the screen. The screen is beyond the last row in layout order. */
enum class RowZone { FRONT, MIDDLE, BACK }

/**
 * Splits the layout's rows into thirds by position: the first third (layout order) is [RowZone.BACK], the last
 * third is [RowZone.FRONT], the rest [RowZone.MIDDLE]. Row i of n falls in zone `3 * (2i + 1) / (2n)` (integer
 * division; 0 = BACK, 1 = MIDDLE, 2 = FRONT), i.e. each row is placed by its midpoint, which keeps the split
 * symmetric: n=19 gives 6 BACK, 7 MIDDLE, 6 FRONT; n=3 one each; n=2 BACK + FRONT; n=1 MIDDLE.
 *
 * A [row] name that is not in the layout is [RowZone.MIDDLE] rather than an error, so that building the zone text
 * of an alert can never be what stops the alarm from ringing.
 */
fun rowZone(layout: SeatLayout, row: String): RowZone {
    val i = layout.rows.indexOfFirst { it.name == row }
    if (i < 0) return RowZone.MIDDLE
    return when (3 * (2 * i + 1) / (2 * layout.rows.size)) {
        0 -> RowZone.BACK
        1 -> RowZone.MIDDLE
        else -> RowZone.FRONT
    }
}

/** The zone of the row holding [seat]: found by row name, else by membership (a later-class seat of a mixed-class row has a qualified [Seat.row]); MIDDLE when not found. */
fun rowZone(layout: SeatLayout, seat: Seat): RowZone {
    val byName = layout.rows.firstOrNull { it.name == seat.row }
    val row = byName ?: layout.rows.firstOrNull { seat in it.seats } ?: return RowZone.MIDDLE
    return rowZone(layout, row.name)
}

/**
 * Picks the seats an alert is about (design §6, "Seat match semantics").
 *
 * Column: a seat's column is its 0-based index within [SeatRow.seats]. Never `Seat.slot`: gap entries are encoded
 * `X000+00`, so a gap has slot 0 and number 0. Two seats are adjacent when their columns differ by 1; a gap entry
 * or a taken seat between them breaks adjacency.
 *
 * Candidates ([candidates]): free seats ([Seat.available]) that satisfy every constraint that is set (AND):
 *  - `rows`: inclusive range. A bound is a row name; when both bounds are names of rows of this layout the range is resolved by the position
 *    of the two rows in the layout (either order), never by alphabet. A bound that is no row's name but the letter ([SeatRow.label]) of
 *    some rows (a hall that restarts its row letters per class names them "Area · C", while a range made without a seat map holds plain
 *    letters) is a letter, and a range with such a bound is a letter range: every row, of every class, whose single-letter label lies
 *    between the two letters (either order; a bound that is a row's name stands for that row's letter). A bound that is neither a row's
 *    name nor a row's label leaves no allowed rows, so nothing matches.
 *  - `centre`: the seat's midpoint lies in the middle half of its row's non-gap column span, bounds inclusive.
 *    The span runs from the first to the last non-gap column (aisles inside it count, leading and trailing gap
 *    entries do not). With `p` the seat's offset in the span and `w` the span width, a seat is centre when
 *    `w <= 4p + 2 <= 3w`, which rounds symmetrically (40 wide: offsets 10..29; 39 wide: 10..28; 7 wide: 2..4).
 *  - `category`: the legend name of the seat's category letter (the letter itself if the legend lacks it) contains
 *    the text, case-insensitive. A blank text is no constraint.
 *  - `pickedSeatIds` (when non-null) replaces `rows`, `centre` and `category`: candidates are the free seats among
 *    the picked ones, in any row. A picked wheelchair seat counts whatever `includeAccessible` says (the user chose it; the option only
 *    matters for what is not picked: the area presets that build the picked set, and "any seat").
 *
 * Choice ([match]): `together` needs [SeatPreference.count] candidates in adjacent columns of one row; otherwise any
 * [SeatPreference.count] candidates. Each option (the group, or a single seat when not together) is ranked by
 *  1. distance from the option's midpoint column to the midpoint of its row's non-gap span (smaller first),
 *  2. distance of its row's position from the middle of the allowed rows (the range, or all rows when there is no
 *     range or seats are picked),
 *  3. earlier row in layout order, 4. lower start column,
 * and the first option (together) or the first `count` options (not together) win. The result is in layout order
 * (row position, then column), not ranking order. Returns null when there are not enough candidates.
 *
 * Newly opened seats ([match]'s `newlyOpened`): when it is not null the match must contain at least one seat whose id is in it
 * (design 5.4.1, "ring only on newly opened seats"). The rules above are unchanged: among the options that contain such a seat the
 * ranking decides (for Together, the best group that holds one; otherwise the best `count` seats, and when none of them is a newly
 * opened seat the least preferred is replaced by the best-ranked newly opened one). Null returns exactly what it always did.
 *
 * `watchSeats` is not looked at: whether to watch seats is the caller's decision.
 *
 * @throws IllegalArgumentException if `count` is outside 1..6.
 */
object SeatMatcher {
    private const val MAX_COUNT = 6

    private class Choice(val row: Int, val start: Int, val size: Int, val centreDistance: Int, val rowDistance: Int)

    private val RANKING = compareBy<Choice>({ it.centreDistance }, { it.rowDistance }, { it.row }, { it.start })

    private class RowCandidates(val row: Int, val first: Int, val last: Int, val candidate: BooleanArray)

    /** The qualifying seats row by row, plus twice the middle position of the allowed rows. */
    private class Qualifying(val rowMiddle2: Int, val rows: List<RowCandidates>)

    /**
     * Every free seat that satisfies the constraints of [pref], in layout order (row position, then column), whatever
     * the seat count or Together: a seat that could not be part of a group is still a qualifying seat. [match]
     * chooses from exactly these seats. This is the list to feed [SeatDedupe.newMatches], so that a seat that stayed
     * free is never reported as new just because the chosen group moved.
     *
     * @throws IllegalArgumentException if `count` is outside 1..6.
     */
    fun candidates(layout: SeatLayout, pref: SeatPreference): List<Seat> =
        qualifying(layout, pref).rows.flatMap { r ->
            layout.rows[r.row].seats.filterIndexed { c, _ -> r.candidate[c] }
        }

    /**
     * Ids of every seat the alert is about, whether it is free or booked right now, never a gap: the free ones are the [candidates].
     * (A booked wheelchair seat cannot be told from any other booked seat, so it is listed; it only matters once it is free.)
     * The engine remembers which of these were seen booked, because only those can be "newly opened" when they come free.
     *
     * @throws IllegalArgumentException if `count` is outside 1..6.
     */
    fun eligibleIds(layout: SeatLayout, pref: SeatPreference): Set<String> =
        qualifying(layout, pref, freeOnly = false).rows.flatMapTo(LinkedHashSet()) { r ->
            layout.rows[r.row].seats.filterIndexed { c, _ -> r.candidate[c] }.map { it.id }
        }

    /**
     * The best [SeatPreference.count] of the [candidates], or null when there are not enough of them. With [newlyOpened] not null the
     * result must also contain one of those seats (see the class doc), else it is null.
     */
    fun match(layout: SeatLayout, pref: SeatPreference, newlyOpened: Set<String>? = null): List<Seat>? {
        val q = qualifying(layout, pref)
        val size = if (pref.together) pref.count else 1
        val choices = ArrayList<Choice>()
        for (r in q.rows) {
            for (start in 0..layout.rows[r.row].seats.size - size) {
                if ((start until start + size).all { r.candidate[it] }) {
                    val centreDistance = abs(2 * start + size - 1 - (r.first + r.last))
                    choices += Choice(r.row, start, size, centreDistance, abs(2 * r.row - q.rowMiddle2))
                }
            }
        }

        val needed = if (pref.together) 1 else pref.count
        val ranked = choices.sortedWith(RANKING)
        var chosen = ranked.take(needed)
        if (chosen.size < needed) return null
        if (newlyOpened != null) {
            fun Choice.opens() = (this.start until this.start + this.size).any { layout.rows[this.row].seats[it].id in newlyOpened }
            if (chosen.none { it.opens() }) {
                val opened = ranked.drop(needed).firstOrNull { it.opens() } ?: return null
                chosen = chosen.dropLast(1) + opened
            }
        }
        return chosen.sortedWith(compareBy({ it.row }, { it.start }))
            .flatMap { layout.rows[it.row].seats.subList(it.start, it.start + it.size) }
    }

    private fun qualifying(layout: SeatLayout, pref: SeatPreference, freeOnly: Boolean = true): Qualifying {
        require(pref.count in 1..MAX_COUNT) { "seat count must be 1..$MAX_COUNT, got ${pref.count}" }
        val rows = layout.rows
        val picked = pref.pickedSeatIds
        val allowed = if (picked != null) rows.indices.toList() else allowedRows(rows, pref.rows).orEmpty()
        val category = if (picked == null) pref.category?.trim()?.takeIf { it.isNotEmpty() } else null
        val centreOnly = picked == null && pref.centre

        val perRow = ArrayList<RowCandidates>()
        for (r in allowed) {
            val seats = rows[r].seats
            val first = seats.indexOfFirst { !it.isGap }
            if (first < 0) continue
            val last = seats.indexOfLast { !it.isGap }
            val width = last - first + 1
            val candidate = BooleanArray(seats.size) { c ->
                val seat = seats[c]
                (if (freeOnly) seat.available else !seat.isGap) && (pref.includeAccessible || !seat.accessible || (picked != null && seat.id in picked)) && when {
                    picked != null -> seat.id in picked
                    centreOnly && !inMiddleHalf(c - first, width) -> false
                    category != null -> categoryName(layout, seat).contains(category, ignoreCase = true)
                    else -> true
                }
            }
            perRow += RowCandidates(r, first, last, candidate)
        }
        return Qualifying(if (allowed.isEmpty()) 0 else allowed.first() + allowed.last(), perRow)
    }

    /** Positions of the allowed rows in layout order, or null when a bound of the range is neither a row's name nor the letter of some row (see the class doc). */
    private fun allowedRows(rows: List<SeatRow>, range: RowRange?): List<Int>? {
        if (range == null) return rows.indices.toList()
        val from = rows.indexOfFirst { it.name == range.from }
        val to = rows.indexOfFirst { it.name == range.to }
        if (from >= 0 && to >= 0) return (minOf(from, to)..maxOf(from, to)).toList()
        val a = boundLetter(rows, from, range.from) ?: return null
        val b = boundLetter(rows, to, range.to) ?: return null
        val letters = minOf(a, b)..maxOf(a, b)
        return rows.indices.filter { r -> rows[r].label.singleOrNull()?.let { it in letters } == true }
    }

    /** The letter a bound stands for: that of the row it names ([index] >= 0), else the bound itself when it is the label of some row; null when it is neither. */
    private fun boundLetter(rows: List<SeatRow>, index: Int, bound: String): Char? =
        if (index >= 0) rows[index].label.singleOrNull() else bound.singleOrNull()?.takeIf { rows.any { r -> r.label == bound } }

    /** [offset] is the seat's 0-based offset from the first non-gap column of a span [width] columns wide. */
    private fun inMiddleHalf(offset: Int, width: Int) = 4 * offset + 2 in width..3 * width

    private fun categoryName(layout: SeatLayout, seat: Seat) = layout.categoryNames[seat.category] ?: seat.category
}

/**
 * Per-show memory of which seats have already been alerted, so that a seat only alerts again after it has been
 * taken and reopened (`alertedSeatKeys` in bms.js).
 *
 * Caller contract:
 *  - Pass [SeatMatcher.candidates] (every qualifying free seat) as `matched`, not the N seats [SeatMatcher.match]
 *    chose. Deduping the chosen seats would re-notify for seats that were free all along whenever the chosen group
 *    moves because another seat was booked.
 *  - Call [newMatches] on every successful poll of that show, with an empty list when nothing qualifies: that call
 *    is also what makes the dedupe forget seats that are no longer free. Never call it for a failed fetch, because
 *    an empty `availableIds` would make it forget every seat and the next good poll would alert them all again.
 *  - Notify only when `SeatMatcher.match(...) != null` and the result is not empty, and show the seats `match`
 *    chose. The result can be any size (fewer or more than the seat count): never compare its size with the count.
 *
 * Not thread-safe: keep it on one coroutine.
 */
class SeatDedupe(initial: Map<String, Set<String>> = emptyMap()) {
    private val alerted = LinkedHashMap<String, Set<String>>()

    init {
        initial.forEach { (show, seats) -> if (seats.isNotEmpty()) alerted[show] = seats.toSet() }
    }

    /**
     * The seats of [matched] (the qualifying seats, see the class doc) not alerted before for [showKey], in
     * [matched] order and once each. [availableIds] are the ids of every seat that is free right now in that show
     * (a superset of [matched]); an alerted seat missing from it is forgotten first, so it alerts again when it
     * reappears.
     */
    fun newMatches(showKey: String, matched: List<Seat>, availableIds: Set<String>): List<Seat> {
        val remembered = alerted[showKey].orEmpty().filterTo(LinkedHashSet()) { it in availableIds }
        val fresh = matched.distinctBy { it.id }.filter { it.id !in remembered }
        remembered += fresh.map { it.id }
        if (remembered.isEmpty()) alerted.remove(showKey) else alerted[showKey] = remembered
        return fresh
    }

    /** A copy of the alerted seat ids per show key, for persisting; restore with `SeatDedupe(snapshot)`. */
    fun snapshot(): Map<String, Set<String>> = alerted.mapValues { it.value.toSet() }
}
