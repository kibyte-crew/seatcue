package app.seatcue.ui.create

import app.seatcue.core.bms.City
import app.seatcue.core.bms.Edition
import app.seatcue.core.bms.Listings
import app.seatcue.core.bms.Movie
import app.seatcue.core.bms.MovieDetails
import app.seatcue.core.bms.Theatre
import app.seatcue.core.bms.TheatreList
import app.seatcue.core.model.AlertSpec
import app.seatcue.core.model.SeatLayout
import app.seatcue.core.model.Show
import app.seatcue.core.model.TimeChips
import app.seatcue.core.model.TimeWindow
import app.seatcue.core.model.TransientBmsException
import app.seatcue.core.model.VenueDay
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

internal val CITY = City("Hyderabad", "hyderabad", "HYD")
internal val MOVIE = Movie("ET00100", "G1", "Monsoon Static", null)
internal val TODAY = LocalDate.of(2025, 12, 12)
internal val SAT = LocalDate.of(2025, 12, 13)
internal val SUN = LocalDate.of(2025, 12, 14)

internal fun show(venue: String, date: String, session: String, attrs: String = "DOLBY CINEMA", hour: Int = 19, title: String = "Monsoon Static") =
    Show(venue, "Venue $venue", date, session, "ET00100", title, "2D", "Telugu", attrs, "Screen 1", LocalDateTime.of(2025, 12, date.takeLast(2).toInt(), hour, 0))

internal class FakeBackend : CreateBackend {
    var city: City? = CITY
    val theatres = listOf(
        Theatre("A", "ALLU Cinemas: Kokapet", "Kokapet", editionFormats = setOf("DOLBY CINEMA 2D", "2D")),
        Theatre("B", "PVR Nexus Mall", "Kukatpally"),
        Theatre("C", "Cinepolis", "Gachibowli"),
    )
    val screenFormats = mutableMapOf("A" to setOf("LASER"), "B" to setOf("DOLBY CINEMA"), "C" to setOf("IMAX"))
    val failFormatsFor = mutableSetOf<String>()
    var failDays = false
    val days = mutableMapOf<Pair<String, String>, List<Show>>()
    var created = mutableListOf<AlertSpec>()
    var syncs = 0
    var searches = 0

    override suspend fun defaultCity() = city
    override suspend fun listings(city: City) = Listings(listOf(MOVIE), emptyList())
    override suspend fun searchMovies(city: City, text: String): List<Movie> { searches++; return listOf(MOVIE) }
    override suspend fun movieDetails(city: City, eventCode: String) = MovieDetails(null, LocalDate.of(2025, 12, 12))
    override suspend fun editions(city: City, eventCode: String) = listOf(Edition("ET00100", "2D", "Telugu"), Edition("ET00101", "2D", "Hindi"))
    override suspend fun theatres(city: City) = TheatreList(theatres, false)
    override suspend fun theatreFormats(theatre: Theatre): Set<String> {
        if (theatre.code in failFormatsFor) throw TransientBmsException("down")
        return screenFormats.getValue(theatre.code)
    }
    override suspend fun venueDay(venueCode: String, date: String): VenueDay {
        if (failDays) throw TransientBmsException("down")
        return VenueDay(venueCode, "Venue $venueCode", date, days[venueCode to date].orEmpty(), 0)
    }
    override suspend fun seatLayout(venueCode: String, sessionId: String) = SeatLayout(emptyMap(), emptyList())
    override suspend fun create(spec: AlertSpec): Long { created += spec; return created.size.toLong() }
    override suspend fun syncService() { syncs++ }
}

@OptIn(ExperimentalCoroutinesApi::class)
class CreateViewModelTest {
    private fun kotlinx.coroutines.test.TestScope.vm(b: FakeBackend) = CreateViewModel(b, backgroundScope, { TODAY }, probeDebounceMs = 0)

    private val CreateViewModel.draft get() = state.value.draft

    @Test fun draftRequiresMovieTheatreDate() = runTest(UnconfinedTestDispatcher()) {
        val vm = vm(FakeBackend())
        assertNull(vm.draft.toSpec())
        vm.selectMovie(MOVIE)
        assertNull(vm.draft.toSpec())
        vm.toggleTheatre("A")
        assertNull(vm.draft.toSpec())
        vm.toggleDate(SAT)
        val spec = vm.draft.toSpec()!!
        assertEquals("Monsoon Static", spec.movieQuery)
        assertEquals("Monsoon Static", spec.movieTitle)
        assertEquals("ET00100", spec.eventCode)
        assertEquals("hyderabad", spec.city)
        assertEquals("HYD", spec.regionCode)
        assertEquals(listOf("A"), spec.venueCodes)
        assertEquals(listOf("20251213"), spec.dates)
        assertNull(spec.format)
        assertTrue(spec.windows.isEmpty())
        assertTrue(spec.languages.isEmpty())
    }

    @Test fun fixedShowSkipsDates() = runTest(UnconfinedTestDispatcher()) {
        val vm = vm(FakeBackend())
        vm.selectMovie(MOVIE); vm.toggleTheatre("A")
        assertNull(vm.draft.toSpec())
        val s = show("A", "20251213", "S1")
        vm.chooseShow(s)
        val spec = vm.draft.toSpec()!!
        assertEquals(s, spec.fixedShow)
        assertEquals(listOf("A"), spec.venueCodes)
        assertEquals(listOf("20251213"), spec.dates)
    }

    @Test fun pickedSeatsClearChips() = runTest(UnconfinedTestDispatcher()) {
        val vm = vm(FakeBackend())
        vm.toggleCentre(); vm.setCategory("Recliner"); vm.setRowRange("F", "H")
        assertTrue(vm.draft.centre)
        vm.togglePicked("G10")
        assertEquals(setOf("G10"), vm.draft.pickedSeatIds)
        assertFalse(vm.draft.centre); assertNull(vm.draft.category); assertNull(vm.draft.rows)
        vm.toggleCentre()
        assertTrue(vm.draft.pickedSeatIds.isEmpty())
        assertTrue(vm.draft.centre)
    }

    @Test fun emptyMovieQueryRejected() = runTest(UnconfinedTestDispatcher()) {
        val b = FakeBackend()
        val vm = vm(b)
        vm.search("   ")
        vm.search("?!...")
        assertEquals(0, b.searches)
        assertNotNull(vm.state.value.queryError)
        assertFalse(vm.useTypedQuery(" -- "))
        assertNull(vm.draft.toSpec())
        assertEquals("", vm.draft.movieQuery)
        vm.search("monsoon")
        assertEquals(1, b.searches)
        assertNull(vm.state.value.queryError)
        assertEquals(listOf(MOVIE), vm.state.value.searchResults)
        assertTrue(vm.useTypedQuery("Monsoon"))
        assertEquals("Monsoon", vm.draft.movieQuery)
    }

    @Test fun savingStartsService() = runTest(UnconfinedTestDispatcher()) {
        val b = FakeBackend()
        val vm = vm(b)
        vm.selectMovie(MOVIE); vm.toggleTheatre("A"); vm.toggleDate(SAT)
        vm.save()
        assertEquals(1, b.created.size)
        assertEquals(1, b.syncs)
        assertTrue(vm.state.value.saved)
    }

    @Test fun saveWithoutValidDraftDoesNothing() = runTest(UnconfinedTestDispatcher()) {
        val b = FakeBackend()
        val vm = vm(b)
        vm.save()
        assertEquals(0, b.created.size); assertEquals(0, b.syncs); assertFalse(vm.state.value.saved)
    }

    @Test fun reviewShowsLiveCount() = runTest(UnconfinedTestDispatcher()) {
        val b = FakeBackend()
        b.days["A" to "20251213"] = listOf(show("A", "20251213", "S1"), show("A", "20251213", "S2"), show("A", "20251213", "S3", title = "Other Movie"))
        val vm = vm(b)
        vm.selectMovie(MOVIE); vm.toggleTheatre("A"); vm.toggleDate(SAT)
        vm.runReviewCheck()
        assertEquals(ReviewCheck.Live(2), vm.state.value.review)
        vm.toggleDate(SUN)
        vm.toggleDate(SAT)   // Saturday off: Sunday has nothing
        vm.runReviewCheck()
        assertEquals(ReviewCheck.None, vm.state.value.review)
    }

    @Test fun reviewCheckFailureStillSaves() = runTest(UnconfinedTestDispatcher()) {
        val b = FakeBackend()
        b.failDays = true
        val vm = vm(b)
        vm.selectMovie(MOVIE); vm.toggleTheatre("A"); vm.toggleDate(SAT)
        vm.runReviewCheck()
        assertEquals(ReviewCheck.Failed, vm.state.value.review)
        vm.save()
        assertEquals(1, b.created.size)
        assertEquals(1, b.syncs)
    }

    @Test fun formatFailureIsPerTheatreAndChipsCount() = runTest(UnconfinedTestDispatcher()) {
        val b = FakeBackend()
        b.failFormatsFor += "C"
        val vm = vm(b)
        vm.toggleTheatre("A"); vm.toggleTheatre("B"); vm.toggleTheatre("C")
        val s = vm.state.value
        assertTrue(s.formats.getValue("A") is TheatreFormats.Ready)
        assertTrue(s.formats.getValue("B") is TheatreFormats.Ready)
        assertEquals(TheatreFormats.Unavailable, s.formats.getValue("C"))
        // A offers LASER + DOLBY CINEMA (edition base), B offers DOLBY CINEMA; C is unavailable but still counts in M.
        val dolby = s.formatChips.first { it.label == "DOLBY CINEMA" }
        assertEquals(setOf("A", "B"), dolby.venueCodes)
        assertEquals(3, s.draft.theatres.size)
        assertEquals(setOf("DOLBY CINEMA", "LASER"), s.formatChips.map { it.label }.toSet())
    }

    @Test fun listedBadgeFromSelectedDates() = runTest(UnconfinedTestDispatcher()) {
        val b = FakeBackend()
        b.days["B" to "20251213"] = listOf(show("B", "20251213", "S9", attrs = "DOLBY CINEMA"))
        val vm = vm(b)
        vm.selectMovie(MOVIE); vm.toggleTheatre("A"); vm.toggleTheatre("B"); vm.toggleDate(SAT)
        assertTrue(vm.state.value.isListed("DOLBY CINEMA"))
        assertFalse(vm.state.value.isListed("LASER"))
        b.failDays = true
        vm.toggleDate(SUN)   // probing fails: no badge, no crash
        assertFalse(vm.state.value.isListed("DOLBY CINEMA"))
    }

    @Test fun timeChipsMapToWindowsAndBack() = runTest(UnconfinedTestDispatcher()) {
        val vm = vm(FakeBackend())
        vm.toggleTimeChip(TimeChip.MORNING); vm.toggleTimeChip(TimeChip.EVENING)
        assertEquals(listOf(TimeChips.MORNING, TimeChips.EVENING), vm.draft.windows)
        vm.toggleTimeChip(TimeChip.ANY)
        assertTrue(vm.draft.windows.isEmpty())
        val custom = TimeWindow(LocalTime.of(18, 30), LocalTime.of(21, 0))
        vm.setCustomWindow(custom)
        assertEquals(listOf(custom), vm.draft.windows)
        assertEquals(setOf(TimeChip.CUSTOM), vm.draft.timeChips)
        val (chips, c) = timeChipsFor(listOf(TimeChips.NIGHT, custom))
        assertEquals(setOf(TimeChip.NIGHT, TimeChip.CUSTOM), chips)
        assertEquals(custom, c)
    }

    @Test fun stepsGateOnTheDraft() = runTest(UnconfinedTestDispatcher()) {
        val vm = vm(FakeBackend())
        assertFalse(vm.next())
        vm.selectMovie(MOVIE)
        assertTrue(vm.next()); assertEquals(Step.THEATRES, vm.state.value.step)
        assertFalse(vm.next())
        vm.toggleTheatre("A"); vm.toggleDate(SAT)
        assertTrue(vm.next()); assertTrue(vm.next()); assertTrue(vm.next())
        assertEquals(Step.REVIEW, vm.state.value.step)
        assertTrue(vm.back()); assertEquals(Step.SEATS, vm.state.value.step)
    }
}
