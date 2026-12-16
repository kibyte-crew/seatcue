package app.seatcue.core.match

import app.seatcue.core.model.Seat
import org.junit.Assert.assertEquals
import org.junit.Test

class SeatDedupeTest {
    private fun seat(row: String, n: Int) = Seat(row, n, n, "A", '1')
    private val a1 = seat("A", 1)
    private val a2 = seat("A", 2)
    private val a3 = seat("A", 3)
    private val a4 = seat("A", 4)

    private fun ids(seats: List<Seat>) = seats.map { it.id }

    @Test fun stillAvailableSeatDoesNotRealert() {
        val d = SeatDedupe()
        assertEquals(listOf("A1", "A2"), ids(d.newMatches("show1", listOf(a1, a2), setOf("A1", "A2", "A3"))))
        assertEquals(emptyList<String>(), ids(d.newMatches("show1", listOf(a1, a2), setOf("A1", "A2", "A3"))))
        assertEquals(emptyList<String>(), ids(d.newMatches("show1", listOf(a1, a2), setOf("A1", "A2"))))
    }

    @Test fun reopenedSeatAlertsAgain() {
        val d = SeatDedupe()
        assertEquals(listOf("A1"), ids(d.newMatches("show1", listOf(a1), setOf("A1"))))
        // booked: nothing matches and the seat is no longer available, even though the matcher found nothing
        assertEquals(emptyList<String>(), ids(d.newMatches("show1", emptyList(), emptySet())))
        assertEquals(listOf("A1"), ids(d.newMatches("show1", listOf(a1), setOf("A1"))))
    }

    @Test fun dedupeIsPerShow() {
        val d = SeatDedupe()
        assertEquals(listOf("A1"), ids(d.newMatches("show1", listOf(a1), setOf("A1"))))
        assertEquals(listOf("A1"), ids(d.newMatches("show2", listOf(a1), setOf("A1"))))
        assertEquals(emptyList<String>(), ids(d.newMatches("show1", listOf(a1), setOf("A1"))))
        // show2 losing the seat does not make show1 forget it
        d.newMatches("show2", emptyList(), emptySet())
        assertEquals(emptyList<String>(), ids(d.newMatches("show1", listOf(a1), setOf("A1"))))
        assertEquals(listOf("A1"), ids(d.newMatches("show2", listOf(a1), setOf("A1"))))
    }

    @Test fun onlyTheNewSeatsOfAMatchAreReturned() {
        val d = SeatDedupe()
        d.newMatches("show1", listOf(a1), setOf("A1", "A2"))
        assertEquals(listOf("A2"), ids(d.newMatches("show1", listOf(a1, a2), setOf("A1", "A2"))))
    }

    @Test fun seatsAlertedEarlierStayRememberedWhileAvailableEvenIfNotMatched() {
        val d = SeatDedupe()
        val all = setOf("A1", "A2", "A3", "A4")
        assertEquals(listOf("A1", "A2"), ids(d.newMatches("show1", listOf(a1, a2), all)))
        assertEquals(listOf("A3", "A4"), ids(d.newMatches("show1", listOf(a3, a4), all)))   // a better group appeared
        assertEquals(emptyList<String>(), ids(d.newMatches("show1", listOf(a1, a2), all)))  // A1, A2 never left
    }

    @Test fun onlyTheSeatThatLeftIsForgotten() {
        val d = SeatDedupe()
        d.newMatches("show1", listOf(a1, a2), setOf("A1", "A2"))
        d.newMatches("show1", listOf(a2), setOf("A2"))                                        // A1 booked
        assertEquals(listOf("A1"), ids(d.newMatches("show1", listOf(a1, a2), setOf("A1", "A2"))))
    }

    @Test fun duplicateSeatsInAMatchAreReturnedOnce() {
        val d = SeatDedupe()
        assertEquals(listOf("A1"), ids(d.newMatches("show1", listOf(a1, a1), setOf("A1"))))
    }

    @Test fun snapshotRoundTrips() {
        val d = SeatDedupe()
        d.newMatches("show1", listOf(a1, a2), setOf("A1", "A2"))
        d.newMatches("show2", listOf(a3), setOf("A3"))
        val snap = d.snapshot()
        assertEquals(mapOf("show1" to setOf("A1", "A2"), "show2" to setOf("A3")), snap)

        val restored = SeatDedupe(snap)
        assertEquals(snap, restored.snapshot())
        assertEquals(emptyList<String>(), ids(restored.newMatches("show1", listOf(a1, a2), setOf("A1", "A2"))))
        restored.newMatches("show1", emptyList(), emptySet())
        assertEquals(listOf("A1", "A2"), ids(restored.newMatches("show1", listOf(a1, a2), setOf("A1", "A2"))))
    }

    @Test fun snapshotIsACopyAndEmptyShowsAreDropped() {
        val d = SeatDedupe()
        d.newMatches("show1", listOf(a1), setOf("A1"))
        val before = d.snapshot()
        d.newMatches("show1", listOf(a1, a2), setOf("A1", "A2"))
        assertEquals(mapOf("show1" to setOf("A1")), before)
        assertEquals(mapOf("show1" to setOf("A1", "A2")), d.snapshot())
        d.newMatches("show1", emptyList(), emptySet())
        assertEquals(emptyMap<String, Set<String>>(), d.snapshot())
    }

    @Test fun constructorCopiesItsInput() {
        val initial = mutableMapOf("show1" to mutableSetOf("A1"))
        val d = SeatDedupe(initial)
        initial["show1"]!!.add("A2")
        initial["show2"] = mutableSetOf("A1")
        assertEquals(mapOf("show1" to setOf("A1")), d.snapshot())
    }
}
