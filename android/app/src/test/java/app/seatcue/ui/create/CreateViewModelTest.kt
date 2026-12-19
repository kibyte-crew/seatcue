package app.seatcue.ui.create

import app.seatcue.core.bms.City
import app.seatcue.core.bms.Edition
import app.seatcue.core.bms.Listings
import app.seatcue.core.bms.Movie
import app.seatcue.core.bms.MovieDetails
import app.seatcue.core.bms.Theatre
import app.seatcue.core.bms.TheatreList
import app.seatcue.core.bms.TheatreMark
import app.seatcue.core.bms.VenueLogos
import app.seatcue.core.bms.chainKey
import app.seatcue.core.bms.SeatLayoutCodec
import app.seatcue.core.model.AlertSpec
import app.seatcue.core.model.RowRange
import app.seatcue.core.model.Seat
import app.seatcue.core.model.SeatLayout
import app.seatcue.core.model.SeatRow
import app.seatcue.core.model.Show
import app.seatcue.core.model.TimeChips
import app.seatcue.core.model.TimeWindow
import app.seatcue.core.model.SoldOutBmsException
import app.seatcue.core.model.TransientBmsException
import app.seatcue.core.model.VenueDay
import app.seatcue.ui.city.CityListState
import app.seatcue.ui.components.FormatLogos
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

/** One row G of [size] seats; the seats whose ids are in [free] are free, the others booked. */
internal fun rowG(free: Set<String>, size: Int = 14) =
    SeatLayout(emptyMap(), listOf(SeatRow("1", "G", "A", (1..size).map { n -> Seat("G", n, n, "A", if ("G$n" in free) '1' else '2') })))

internal class FakeBackend : CreateBackend {
    var city: City? = CITY
    var theatres = listOf(
        Theatre("A", "ALLU Cinemas: Kokapet", "Kokapet", editionFormats = setOf("DOLBY CINEMA 2D", "2D")),
        Theatre("B", "PVR Nexus Mall", "Kukatpally"),
        Theatre("C", "Cinepolis", "Gachibowli"),
    )
    val screenFormats = mutableMapOf("A" to setOf("LASER"), "B" to setOf("DOLBY CINEMA"), "C" to setOf("IMAX"))
    val failFormatsFor = mutableSetOf<String>()
    /** Theatres whose format lookup never answers, so they stay Loading. */
    val stuckFormatsFor = mutableSetOf<String>()
    var failDays = false
    /** Venues whose day lookup fails while the others answer. */
    val failDaysFor = mutableSetOf<String>()
    var failEditions = false
    val days = mutableMapOf<Pair<String, String>, List<Show>>()
    var created = mutableListOf<AlertSpec>()
    var syncs = 0
    val dayCalls = mutableListOf<Pair<String, String>>()
    var savedCity: City? = null
    var nowShowing: List<Movie> = listOf(MOVIE)
    var failListings = false
    var failCities = false
    var failTheatres = false
    var releaseDate: LocalDate = LocalDate.of(2025, 12, 12)
    var theatresFromSearch = false
    var logos: Map<String, String> = mapOf("A" to "https://logos/a.png")
    var chainLogos: Map<String, String> = emptyMap()
    var found: List<Movie> = listOf(MOVIE)
    var searches = 0

    override suspend fun defaultCity() = city
    override suspend fun listings(city: City): Listings { if (failListings) throw TransientBmsException("down"); return Listings(nowShowing, emptyList()) }
    override suspend fun searchMovies(city: City, text: String): List<Movie> { searches++; return found }
    override suspend fun movieDetails(city: City, eventCode: String) = MovieDetails(null, releaseDate)
    override suspend fun editions(city: City, eventCode: String): List<Edition> {
        if (failEditions) throw TransientBmsException("down")
        return listOf(Edition("ET00100", "2D", "Telugu"), Edition("ET00101", "2D", "Hindi"))
    }
    override suspend fun cities(): List<City> { if (failCities) throw TransientBmsException("down"); return listOf(CITY, City("Mumbai", "mumbai", "MUMBAI")) }
    override suspend fun venueLogos(city: City, eventCode: String) = VenueLogos(logos, chainLogos)
    override suspend fun theatres(city: City): TheatreList { if (failTheatres) throw TransientBmsException("down"); return TheatreList(theatres, theatresFromSearch) }
    override suspend fun setDefaultCity(city: City) { savedCity = city }
    override suspend fun theatreFormats(theatre: Theatre): Set<String> {
        if (theatre.code in stuckFormatsFor) kotlinx.coroutines.awaitCancellation()
        if (theatre.code in failFormatsFor) throw TransientBmsException("down")
        return screenFormats.getValue(theatre.code)
    }
    override suspend fun venueDay(venueCode: String, date: String): VenueDay {
        dayCalls += venueCode to date
        if (failDays || venueCode in failDaysFor) throw TransientBmsException("down")
        return VenueDay(venueCode, "Venue $venueCode", date, days[venueCode to date].orEmpty(), 0)
    }
    var layout = SeatLayout(emptyMap(), emptyList())
    var failLayout = false
    var soldOutLayout = false
    /** When set, seatLayout() waits for it (a Review look at a fixed show's seats stays in flight). */
    var layoutGate: kotlinx.coroutines.CompletableDeferred<Unit>? = null
    override suspend fun seatLayout(venueCode: String, sessionId: String): SeatLayout { layoutGate?.await(); if (soldOutLayout) throw SoldOutBmsException("sold out"); if (failLayout) throw TransientBmsException("down"); return layout }
    /** When set, create() waits for it, so the screen stays in Saving. */
    var createGate: kotlinx.coroutines.CompletableDeferred<Unit>? = null
    override suspend fun create(spec: AlertSpec): Long { createGate?.await(); created += spec; return created.size.toLong() }
    override suspend fun syncService() { syncs++ }
}

@OptIn(ExperimentalCoroutinesApi::class)
class CreateViewModelTest {
    private fun kotlinx.coroutines.test.TestScope.vm(b: FakeBackend) = CreateViewModel(b, backgroundScope, { TODAY }, probeDebounceMs = 0)

    private val CreateViewModel.draft get() = state.value.draft

    @Test fun languagesLoadForTeluguMovie() = runTest(UnconfinedTestDispatcher()) {
        val server = mockwebserver3.MockWebServer().apply {
            dispatcher = object : mockwebserver3.Dispatcher() {
                override fun dispatch(request: mockwebserver3.RecordedRequest) = mockwebserver3.MockResponse.Builder()
                    .body(javaClass.getResource("/fixtures/movieday-hyderabad-ET00526528-20261217-single-edition.json")!!.readText()).build()
            }
            start()
        }
        try {
            val api = app.seatcue.core.bms.LookupApi(
                app.seatcue.core.bms.BmsHttp(okhttp3.OkHttpClient(), app.seatcue.core.bms.RequestQueue(clock = { 0L }, sleeper = { })), server.url("/"),
            )
            val backend = object : CreateBackend by FakeBackend() {
                override suspend fun editions(city: City, eventCode: String) = api.editions(city, eventCode, null)
                override suspend fun venueLogos(city: City, eventCode: String) = api.venueLogos(city, eventCode)
            }
            val vm = CreateViewModel(backend, backgroundScope, { TODAY }, probeDebounceMs = 0)
            vm.selectMovie(Movie("ET00526528", "EG00527627", "Idupu Kayitham", null))
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                kotlinx.coroutines.withTimeout(5000) { while (vm.state.value.editionLanguages.isEmpty()) kotlinx.coroutines.delay(20) }
            }
            assertTrue(vm.state.value.editionLanguages.contains("Telugu"))
            assertEquals(TheatreMark.Logo(CHAIN_ICONS + "amb.png"), vm.state.value.logoFor("AMBH", "AMB Cinemas: Gachibowli"))
        } finally { server.close() }
    }

    @Test fun listingsFollowTheCityStoredWhenCreateOpens() = runTest(UnconfinedTestDispatcher()) {
        val asked = mutableListOf<City>()
        val stored = FakeBackend()
        val backend = object : CreateBackend by stored {
            override suspend fun listings(city: City): Listings { asked += city; return stored.listings(city) }
        }
        val blr = City("Bengaluru", "bengaluru", "BANG")
        CreateViewModel(backend, backgroundScope, { TODAY }, probeDebounceMs = 0)
        stored.city = blr   // picked in Settings or Setup between two visits to Create
        CreateViewModel(backend, backgroundScope, { TODAY }, probeDebounceMs = 0)
        assertEquals(listOf(CITY, blr), asked)
    }

    private val CHAIN_ICONS = "https://assets-in.bmscdn.com/moviesmaster/movies-showtimes/v4/cinema-icon/"

    @Test fun missingHintPerStep() {
        val th = Theatre("A", "ALLU Cinemas: Kokapet", "Kokapet")
        fun at(step: Step, d: Draft = Draft()) = CreateState(step = step, draft = d).missingHint()
        assertEquals("Pick a movie", at(Step.MOVIE))
        assertEquals("Pick a theatre and a date", at(Step.THEATRES))
        assertEquals("Pick a date", at(Step.THEATRES, Draft(theatres = listOf(th))))
        assertEquals("Pick a theatre", at(Step.THEATRES, Draft(dates = setOf(SAT))))
        assertNull(at(Step.THEATRES, Draft(theatres = listOf(th), dates = setOf(SAT))))
        assertNull(at(Step.SHOW)); assertNull(at(Step.SEATS)); assertNull(at(Step.REVIEW))
    }

    @Test fun chainKeyFromNames() {
        assertEquals("pvr", chainKey("PVR: Nexus Mall"))
        assertEquals("pvr", chainKey("PVR:Nexus"))
        assertEquals("amb cinemas", chainKey("AMB Cinemas: Gachibowli"))
        assertEquals("asian lakshmikala cinepride", chainKey("Asian Lakshmikala Cinepride: Moosapet"))
        assertEquals("prasads multiplex", chainKey("Prasads Multiplex: Hyderabad"))
        assertEquals("sri krishna 70mm", chainKey("Sri Krishna 70MM"))
    }

    @Test fun genericFirstWordsStaySeparate() {
        val s = CreateState(venueLogos = VenueLogos(byChain = mapOf(chainKey("Sri Mayuri: X") to "https://logos/a.png")))
        assertEquals(TheatreMark.Logo("https://logos/a.png"), s.logoFor("S1", "Sri Mayuri: Y"))
        assertEquals(TheatreMark.Monogram("SR"), s.logoFor("S2", "Sri Ramulu: Y"))
    }

    @Test fun seedMatchesByPrefix() {
        val s = CreateState()
        assertEquals(TheatreMark.Logo(CHAIN_ICONS + "asian.png"), s.logoFor("X", "Asian Mukta A2: Z"))
        assertEquals(TheatreMark.Logo(CHAIN_ICONS + "pvr.png"), s.logoFor("X", "PVR ICON: Hitech"))
        assertEquals(TheatreMark.Logo(CHAIN_ICONS + "movie-max.png"), s.logoFor("X", "MovieMax: AMR, ECIL"))
        assertEquals(TheatreMark.Monogram("AS"), s.logoFor("X", "Asiana Hall: W"))
        assertEquals(TheatreMark.Monogram("AA"), s.logoFor("X", "AAA Cinemas: Ameerpet"))
    }

    @Test fun venueLogoWinsAndDefaultIsNeverUsed() = runTest(UnconfinedTestDispatcher()) {
        val b = FakeBackend().apply { logos = mapOf("A" to "https://logos/a.png", "B" to CHAIN_ICONS + "default.png", "C" to CHAIN_ICONS + "Default_1.png") }
        val vm = vm(b)
        vm.selectMovie(MOVIE)
        assertEquals(TheatreMark.Logo("https://logos/a.png"), vm.state.value.logoFor("A", "ALLU Cinemas: Kokapet"))
        assertEquals(TheatreMark.Monogram("UK"), vm.state.value.logoFor("C", "UK Cineplex: Nacharam"))
        assertEquals(TheatreMark.Monogram("AR"), vm.state.value.logoFor("B", "Arjun 70MM: Kukatpally"))
    }

    @Test fun chainLogoCoversOtherVenues() = runTest(UnconfinedTestDispatcher()) {
        val b = FakeBackend().apply { logos = mapOf("PVNX" to "https://logos/x/pvr-special.png"); chainLogos = mapOf("pvr" to "https://logos/x/pvr-special.png") }
        val vm = vm(b)
        vm.selectMovie(MOVIE)
        assertEquals(TheatreMark.Logo("https://logos/x/pvr-special.png"), vm.state.value.logoFor("PVIN", "PVR: Inorbit"))
    }

    @Test fun seedTableCoversFirstUse() {
        assertEquals(TheatreMark.Logo(CHAIN_ICONS + "amb.png"), CreateState().logoFor("AMBH", "AMB Cinemas: Gachibowli"))
    }

    @Test fun monogramForUnknownChain() {
        assertEquals(TheatreMark.Monogram("AL"), CreateState().logoFor("ALUC", "ALLU Cinemas: Kokapet"))
    }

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

    @Test fun markingSeatsClearsTheFlagsOfAMaplessPick() = runTest(UnconfinedTestDispatcher()) {
        val vm = vm(FakeBackend())
        vm.selectMovie(MOVIE); vm.toggleTheatre("A")
        vm.chooseShow(show("A", "20251213", "S1"))
        vm.setCategory("Recliner"); vm.applyPreset(SeatPreset.Rows("F", "H"))
        assertEquals(RowRange("F", "H"), vm.draft.rows)
        vm.toggleSeat("G10")
        assertEquals(setOf("G10"), vm.draft.pickedSeatIds)
        assertFalse(vm.draft.centre); assertNull(vm.draft.category); assertNull(vm.draft.rows)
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

    @Test fun languageLookupFailureIsFlaggedAndRetryable() = runTest(UnconfinedTestDispatcher()) {
        val b = FakeBackend().apply { failEditions = true }
        val logs = mutableListOf<String>()
        val vm = CreateViewModel(b, backgroundScope, { TODAY }, probeDebounceMs = 0, log = { logs += it })
        vm.selectMovie(MOVIE)
        assertTrue("the failure is not silent", vm.state.value.editionsFailed)
        assertTrue(vm.state.value.editionLanguages.isEmpty())
        assertTrue("and is logged: $logs", logs.any { "languages" in it && MOVIE.eventCode in it })

        b.failEditions = false
        vm.retryEditions()
        assertFalse(vm.state.value.editionsFailed)
        assertEquals(listOf("Telugu", "Hindi"), vm.state.value.editionLanguages)
    }

    @Test fun anotherMovieStartsWithoutTheLanguageFailure() = runTest(UnconfinedTestDispatcher()) {
        val b = FakeBackend().apply { failEditions = true }
        val vm = vm(b)
        vm.selectMovie(MOVIE)
        assertTrue(vm.state.value.editionsFailed)
        b.failEditions = false
        vm.selectMovie(Movie("ET00200", "G2", "Other", null))
        assertFalse(vm.state.value.editionsFailed)
        assertEquals(listOf("Telugu", "Hindi"), vm.state.value.editionLanguages)
        b.failEditions = true
        vm.selectMovie(MOVIE)
        vm.useTypedQuery("something typed")   // no movie any more: nothing to retry, nothing to apologise for
        assertFalse(vm.state.value.editionsFailed)
    }

    @Test fun failedFormatsCanBeRetried() = runTest(UnconfinedTestDispatcher()) {
        val b = FakeBackend()
        b.failFormatsFor += "C"
        val vm = vm(b)
        vm.toggleTheatre("A"); vm.toggleTheatre("C")
        assertEquals(TheatreFormats.Unavailable, vm.state.value.formats.getValue("C"))
        b.failFormatsFor -= "C"
        vm.retryFormats("C")
        assertEquals(TheatreFormats.Ready(setOf("IMAX")), vm.state.value.formats.getValue("C"))
        vm.retryFormats("B")   // not ticked: nothing happens
        assertFalse("B" in vm.state.value.formats)
    }

    @Test fun partialListedFailureIsLoggedAndFlagged() = runTest(UnconfinedTestDispatcher()) {
        val b = FakeBackend()
        b.failDaysFor += "B"
        b.days["A" to "20251213"] = listOf(show("A", "20251213", "S1"))
        val logs = mutableListOf<String>()
        val vm = CreateViewModel(b, backgroundScope, { TODAY }, probeDebounceMs = 0, log = { logs += it })
        vm.selectMovie(MOVIE); vm.toggleTheatre("A"); vm.toggleTheatre("B"); vm.toggleDate(SAT)
        val s = vm.state.value
        assertEquals(1, s.listedShows.size)
        assertFalse("something was found, so the lookup did not fail as a whole", s.listedFailed)
        assertTrue("but a theatre was not checked", s.listedPartial)
        assertTrue("logged with the venue: $logs", logs.any { "Listed-shows" in it && "B " in it })

        b.failDaysFor.clear()
        vm.retryListed()
        assertFalse(vm.state.value.listedPartial)
    }

    @Test fun formatFitSplitsVenues() = runTest(UnconfinedTestDispatcher()) {
        val b = FakeBackend()
        b.failFormatsFor += "C"
        val vm = vm(b)
        vm.toggleTheatre("A"); vm.toggleTheatre("B"); vm.toggleTheatre("C")
        // A and B offer DOLBY CINEMA, C's lookup failed.
        assertEquals(FormatFit(listing = setOf("A", "B"), notListing = emptySet(), unknown = setOf("C")), vm.state.value.formatFit("DOLBY CINEMA"))
        // Only A offers LASER; B is known and lacks it.
        assertEquals(FormatFit(listing = setOf("A"), notListing = setOf("B"), unknown = setOf("C")), vm.state.value.formatFit("LASER"))
    }

    @Test fun formatGoneFallsBackToAny() = runTest(UnconfinedTestDispatcher()) {
        val b = FakeBackend()
        val vm = vm(b)
        vm.toggleTheatre("A"); vm.toggleTheatre("C")
        vm.selectFormat("IMAX")
        assertEquals("IMAX", vm.draft.format)
        vm.toggleTheatre("C")   // the only theatre offering IMAX is gone
        assertNull(vm.draft.format)
        assertEquals(setOf("DOLBY CINEMA", "LASER"), vm.state.value.formatChips.map { it.label }.toSet())
    }

    @Test fun retryTheatresReloadsAfterAFailure() = runTest(UnconfinedTestDispatcher()) {
        val b = FakeBackend().apply { failTheatres = true }
        val vm = vm(b)
        assertTrue(vm.state.value.theatresFailed)
        b.failTheatres = false
        vm.retryTheatres()
        assertFalse(vm.state.value.theatresFailed)
        assertEquals(3, vm.state.value.theatres.size)
    }

    @Test fun formatDisplayNamesUseTheMocksCase() {
        assertEquals("Dolby Cinema", FormatLogos.displayName("DOLBY CINEMA"))
        assertEquals("Laser 4K Atmos", FormatLogos.displayName("LASER 4K ATMOS"))
        assertEquals("IMAX", FormatLogos.displayName("IMAX"))
        assertEquals("4DX", FormatLogos.displayName("4DX"))
        assertEquals("ScreenX", FormatLogos.displayName("SCREENX"))
        assertEquals("Laser MS Infvsn", FormatLogos.displayName("LASER MS INFVSN"))  
        assertEquals("MS Infvsn", FormatLogos.displayName("MS INFVSN"))
    }

    @Test fun chipTextDropsBrandWords() {
        assertEquals("", FormatLogos.chipText("4DX"))
        assertEquals("", FormatLogos.chipText("DOLBY CINEMA"))
        assertEquals("Laser 4K", FormatLogos.chipText("LASER 4K ATMOS"))
        assertEquals("2D", FormatLogos.chipText("IMAX 2D"))
        assertEquals("MS Infvsn", FormatLogos.chipText("MS INFVSN"))
    }

    @Test fun dateChipLabelIsOneLine() {
        val release = LocalDate.of(2025, 12, 12)
        assertEquals("Sat 13 · Weekend", dateChipLabel(SAT, release))
        assertEquals("Fri 12 · Opening day", dateChipLabel(TODAY, release))
        assertEquals("Thu 11 · Premiere", dateChipLabel(LocalDate.of(2025, 12, 11), release))
        assertEquals("Mon 15", dateChipLabel(LocalDate.of(2025, 12, 15), release))
        assertEquals("Sat 13", dateChipLabel(SAT, null))
    }

    @Test fun probeFillsListedShowsAndSurvivesFailure() = runTest(UnconfinedTestDispatcher()) {
        val b = FakeBackend()
        b.days["B" to "20251213"] = listOf(show("B", "20251213", "S9", attrs = "DOLBY CINEMA"))
        val vm = vm(b)
        vm.selectMovie(MOVIE); vm.toggleTheatre("A"); vm.toggleTheatre("B"); vm.toggleDate(SAT)
        assertEquals(listOf("S9"), vm.state.value.listedShows.map { it.sessionId })
        b.failDays = true
        vm.toggleDate(SUN)   // probing fails: no crash; Saturday's answer is cached, so its badge stays
        assertEquals(listOf("S9"), vm.state.value.listedShows.map { it.sessionId })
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

    @Test fun changingShowClearsPickedSeats() = runTest(UnconfinedTestDispatcher()) {
        val vm = vm(FakeBackend())
        vm.selectMovie(MOVIE); vm.toggleTheatre("A")
        vm.chooseShow(show("A", "20251213", "S1")); vm.toggleSeat("G10")
        assertEquals(setOf("G10"), vm.draft.pickedSeatIds)
        vm.chooseShow(show("A", "20251213", "S2"))
        assertTrue(vm.draft.pickedSeatIds.isEmpty())
        assertNull(vm.state.value.layout)
        assertNull(vm.draft.toSpec()!!.seats.pickedSeatIds)
    }

    @Test fun nullingShowClearsPickedSeats() = runTest(UnconfinedTestDispatcher()) {
        val actions = listOf<(CreateViewModel) -> Unit>(
            { it.chooseShow(null) }, { it.toggleTheatre("B") }, { it.toggleDate(SUN) }, { it.toggleLanguage("Telugu") },
            { it.selectFormat("LASER") }, { it.toggleTimeChip(TimeChip.EVENING) }, { it.anyLanguage() },
            { it.selectMovie(MOVIE.copy(eventCode = "ET-OTHER", title = "Other")) }, { it.clearMovie() }, { it.useTypedQuery("Other") },
        )
        for (act in actions) {
            val vm = vm(FakeBackend())
            vm.selectMovie(MOVIE); vm.toggleTheatre("A"); vm.toggleDate(SAT)
            vm.chooseShow(show("A", "20251213", "S1")); vm.toggleSeat("G10")
            act(vm)
            assertNull(vm.draft.fixedShow); assertTrue(vm.draft.pickedSeatIds.isEmpty())
            vm.toggleSeat("G11")   // no fixed show: nothing to mark
            assertTrue(vm.draft.pickedSeatIds.isEmpty())
        }
    }

    @Test fun specNeverHasPickedSeatsWithoutFixedShow() {
        val d = Draft(
            city = CITY, movie = MOVIE, movieQuery = MOVIE.title, theatres = listOf(Theatre("A", "A", "")), dates = setOf(SAT),
            pickedSeatIds = setOf("G10"), fixedShow = null,
        )
        assertNull(d.toSpec()!!.seats.pickedSeatIds)
        assertEquals(setOf("G10"), d.copy(fixedShow = show("A", "20251213", "S1")).toSpec()!!.seats.pickedSeatIds)
    }

    @Test fun changingCityResetsDependentChoices() = runTest(UnconfinedTestDispatcher()) {
        val b = FakeBackend()
        val vm = vm(b)
        vm.selectMovie(MOVIE); vm.toggleTheatre("A"); vm.toggleDate(SAT); vm.selectFormat("LASER")
        vm.chooseShow(show("A", "20251213", "S1")); vm.toggleSeat("G10")
        vm.changeCity(City("Mumbai", "mumbai", "MUMBAI"))
        val d = vm.draft
        assertEquals("Mumbai", d.city!!.name); assertEquals("Mumbai", b.savedCity!!.name)
        assertNull(d.movie); assertTrue(d.theatres.isEmpty()); assertTrue(d.dates.isEmpty())
        assertNull(d.format); assertNull(d.fixedShow); assertTrue(d.pickedSeatIds.isEmpty())
        assertTrue(vm.state.value.formats.isEmpty()); assertTrue(vm.state.value.listedShows.isEmpty())
        assertFalse(vm.state.value.theatresLoading)   // the new city's theatres were fetched
    }

    @Test fun pickingTheCurrentCityKeepsTheMovie() = runTest(UnconfinedTestDispatcher()) {
        val b = FakeBackend()
        val vm = vm(b)
        vm.selectMovie(MOVIE)
        vm.changeCity(CITY)
        assertEquals(MOVIE, vm.draft.movie)
        assertNull(b.savedCity)
    }

    @Test fun topMoviesIsTheFirstTenNowShowing() = runTest(UnconfinedTestDispatcher()) {
        val b = FakeBackend().apply { nowShowing = (1..12).map { Movie("ET$it", "G$it", "Movie $it", null) } }
        val vm = vm(b)
        assertEquals((1..10).map { "ET$it" }, vm.state.value.topMovies.map { it.eventCode })
        assertTrue(CreateState().topMovies.isEmpty())
    }

    @Test fun retryListingsReloadsAfterFailure() = runTest(UnconfinedTestDispatcher()) {
        val b = FakeBackend().apply { failListings = true }
        val vm = vm(b)
        assertNull(vm.state.value.listings); assertFalse(vm.state.value.listingsLoading)
        b.failListings = false
        vm.retryListings()
        assertEquals(listOf(MOVIE), vm.state.value.topMovies)
    }

    @Test fun cityListLoadsOnOpenAndRetriesAfterFailure() = runTest(UnconfinedTestDispatcher()) {
        val b = FakeBackend().apply { failCities = true }
        val vm = vm(b)
        assertEquals(CityListState.Loading, vm.state.value.cities)   // nothing is fetched until the sheet opens
        vm.loadCities()
        assertTrue(vm.state.value.cities is CityListState.Failed)
        b.failCities = false
        vm.retryCities()
        assertEquals(2, (vm.state.value.cities as CityListState.Ready).cities.size)
    }

    @Test fun probesAreDateMajorAndCached() = runTest(UnconfinedTestDispatcher()) {
        assertEquals(listOf("A" to "d1", "B" to "d1", "A" to "d2", "B" to "d2"), probePairs(listOf("A", "B"), listOf("d1", "d2")))
        val b = FakeBackend()
        val vm = vm(b)
        vm.selectMovie(MOVIE); vm.toggleTheatre("A"); vm.toggleDate(SAT)
        assertEquals(listOf("A" to "20251213"), b.dayCalls.takeLast(1))
        b.dayCalls.clear()
        vm.toggleDate(SUN); vm.toggleDate(SUN); vm.toggleDate(SUN)   // on, off, on: only the first Sunday fetch hits the network
        assertEquals(listOf("A" to "20251214"), b.dayCalls)
        b.dayCalls.clear()
        vm.runReviewCheck()   // everything it needs is cached
        assertTrue(b.dayCalls.isEmpty())
        assertEquals(ReviewCheck.None, vm.state.value.review)
    }

    @Test fun partialProbeIsReported() = runTest(UnconfinedTestDispatcher()) {
        val b = FakeBackend()
        val vm = vm(b)
        vm.selectMovie(MOVIE); vm.toggleTheatre("A"); vm.toggleTheatre("B"); vm.toggleTheatre("C")
        (0L..4L).forEach { vm.toggleDate(SAT.plusDays(it)) }   // 3 theatres x 5 dates = 15 theatre-dates
        assertEquals(Coverage(12, 15), vm.state.value.listedCoverage)
        vm.runReviewCheck()
        assertEquals(ReviewCheck.None, vm.state.value.review)
        assertEquals(Coverage(12, 15), vm.state.value.reviewCoverage)
        // The cut falls on the last date: the first four dates are fully checked.
        assertTrue(b.dayCalls.none { it.second == "20251217" } || b.dayCalls.count { it.second == "20251217" } < 3)
        vm.toggleDate(SAT.plusDays(4)); vm.toggleDate(SAT.plusDays(3))   // 9 theatre-dates: complete
        vm.runReviewCheck()
        assertNull(vm.state.value.reviewCoverage); assertNull(vm.state.value.listedCoverage)
    }

    // ---- Seats: the marked set, Seats needed and the presets (design 5.4.1) ----

    private val alucLayout get() = SeatLayoutCodec.parse(javaClass.getResource("/fixtures/seatlayout-ALUC-8083.decrypted.txt")!!.readText().trimEnd('\n', '\r'))

    /** A view model on the Seats step of a fixed show whose layout has loaded. */
    private fun kotlinx.coroutines.test.TestScope.onSeats(b: FakeBackend = FakeBackend().apply { layout = alucLayout }): CreateViewModel {
        val vm = vm(b)
        vm.selectMovie(MOVIE); vm.toggleTheatre("A"); vm.toggleDate(SAT)
        vm.chooseShow(show("A", "20251213", "S1"))
        assertTrue(vm.next()); assertTrue(vm.next()); assertTrue(vm.next())
        assertEquals(Step.SEATS, vm.state.value.step)
        return vm
    }

    private val CreateViewModel.marked get() = draft.pickedSeatIds
    private fun CreateViewModel.pref() = draft.toSpec()!!.seats
    private fun CreateViewModel.rowIndex(name: String) = state.value.layout!!.rows.indexOfFirst { it.name == name }

    private fun CreateViewModel.bookedIds(n: Int) = state.value.layout!!.rows.flatMap { it.seats }.filter { !it.isGap && !it.available }.map { it.id }.take(n).toSet()

    @Test fun markedBookedSeatsCountTowardsTheCapAndTheStepper() = runTest(UnconfinedTestDispatcher()) {
        // R18: Seats needed is capped by the marked count, and a booked marked seat is a marked seat.
        val vm = onSeats()
        val booked = vm.bookedIds(8)
        assertEquals(8, booked.size)
        vm.paint(booked.take(3).toSet(), true)
        assertEquals(3, vm.draft.maxSeatsNeeded); assertEquals(3, vm.draft.seatsNow)
        vm.setSeatsNeeded(5)
        assertEquals("N 5 of 3 marked booked seats can only ever be 3", 3, vm.pref().count)
        vm.paint(booked, true)
        assertEquals(8, vm.marked.size); assertEquals(6, vm.draft.maxSeatsNeeded); assertEquals(5, vm.pref().count)
        assertEquals("every marked seat is booked today, and all of them are kept", booked, vm.pref().pickedSeatIds)
    }

    @Test fun rowTapIncludesBookedSeats() = runTest(UnconfinedTestDispatcher()) {
        val vm = onSeats()
        val layout = vm.state.value.layout!!
        val h = vm.rowIndex("H")
        val bookedInRow = layout.rows[h].seats.filter { !it.isGap && !it.available }.map { it.id }
        assertTrue("row H has booked seats on this show", bookedInRow.isNotEmpty())
        vm.toggleRow(h)
        assertTrue(vm.marked.containsAll(bookedInRow))
        assertEquals(layout.rows[h].seats.count { !it.isGap }, vm.marked.size)
        vm.toggleRow(h)
        assertTrue(vm.marked.isEmpty())
    }

    @Test fun tapAndDragMarkBookedSeats() = runTest(UnconfinedTestDispatcher()) {
        val vm = onSeats()
        val booked = vm.bookedIds(2).toList()
        vm.toggleSeat(booked[0])
        assertEquals(setOf(booked[0]), vm.marked)
        vm.paint(setOf(booked[1]), true)
        assertEquals(booked.toSet(), vm.marked)
        vm.toggleSeat(booked[0]); vm.paint(setOf(booked[1]), false)
        assertTrue(vm.marked.isEmpty())
    }

    /** GOLD row A (wheelchair seats A3 and A6) and PLATINUM row B (wheelchair seat B3). */
    private fun chairHall(): SeatLayout {
        fun row(name: String, cat: String, vararg st: Char) = app.seatcue.core.model.SeatRow(name, name, cat, st.mapIndexed { i, c -> app.seatcue.core.model.Seat(name, i + 1, i + 1, cat, c) })
        return SeatLayout(mapOf("A" to "GOLD", "B" to "PLATINUM"), listOf(row("A", "A", '1', '1', '7', '1', '1', '8', '1', '1'), row("B", "B", '1', '1', '7', '1')))
    }

    @Test fun presetsSkipAccessibleUnlessToggled() = runTest(UnconfinedTestDispatcher()) {
        val vm = onSeats(FakeBackend().apply { layout = chairHall() })
        val l = vm.state.value.layout!!
        val chairs = setOf("A3", "A6", "B3")
        vm.applyPreset(SeatPreset.Rows("A", "B"))
        assertEquals("by default the wheelchair seats stay out of what a preset marks", SeatSelection.presetRows(l, "A", "B", false), vm.marked)
        assertTrue(vm.marked.none { it in chairs })
        assertEquals(SeatPreset.Rows("A", "B"), vm.selectedPreset())
        vm.setIncludeAccessible(true)
        assertEquals("the option moves the lit preset's marks with it, so the chip stays lit", SeatSelection.presetRows(l, "A", "B", true), vm.marked)
        assertTrue(vm.marked.containsAll(chairs)); assertEquals(SeatPreset.Rows("A", "B"), vm.selectedPreset())
        vm.applyPreset(SeatPreset.Category("PLATINUM"))
        assertEquals(setOf("B1", "B2", "B3", "B4"), vm.marked)
        vm.setIncludeAccessible(false)
        assertEquals(setOf("B1", "B2", "B4"), vm.marked); assertEquals(SeatPreset.Category("PLATINUM"), vm.selectedPreset())
        vm.applyPreset(SeatPreset.Centre)
        assertTrue(vm.marked.none { it in chairs })
    }

    @Test fun theOptionLeavesHandMadeMarksAlone() = runTest(UnconfinedTestDispatcher()) {
        val vm = onSeats(FakeBackend().apply { layout = chairHall() })
        vm.toggleSeat("A3"); vm.toggleSeat("A1")          // A3 is a wheelchair seat
        assertEquals(setOf("A1", "A3"), vm.marked)
        vm.setIncludeAccessible(true); vm.setIncludeAccessible(false)
        assertEquals(setOf("A1", "A3"), vm.marked)
        assertEquals("the marked wheelchair seat is in the alert with the option off", setOf("A1", "A3"), vm.pref().pickedSeatIds)
        assertFalse(vm.pref().includeAccessible)
        vm.applyPreset(SeatPreset.AnySeat)
        assertNull(vm.pref().pickedSeatIds); assertFalse("Any seat takes wheelchair seats only when asked to", vm.pref().includeAccessible)
        vm.setIncludeAccessible(true)
        assertTrue(vm.pref().includeAccessible)
    }

    @Test fun theStepperCapAndTheAreaWordingCountMarkedWheelchairSeats() = runTest(UnconfinedTestDispatcher()) {
        val vm = onSeats(FakeBackend().apply { layout = chairHall() })
        vm.toggleSeat("A3"); vm.toggleSeat("A6"); vm.toggleSeat("B3")
        assertEquals(3, vm.draft.maxSeatsNeeded)
        vm.setSeatsNeeded(3)
        assertEquals("every marked seat counts for the matcher, wheelchair or not, so N of 3 is meetable", 3, vm.pref().count)
        val matcher = app.seatcue.core.match.SeatMatcher.candidates(vm.state.value.layout!!, vm.pref()).map { it.id }.toSet()
        assertEquals(vm.marked, matcher)
    }

    // ---- Clear the marks, with undo (owner, 5.4.1) ----

    @Test fun clearEmptiesMarksAndResetsNeeded() = runTest(UnconfinedTestDispatcher()) {
        val vm = onSeats()
        vm.paint((1..5).map { "G$it" }.toSet(), true)
        assertEquals(5, vm.draft.seatsNeeded)
        vm.clearMarks()
        assertTrue(vm.marked.isEmpty())
        assertEquals("R19: the stepper was only following the marks, so it is back to its default", 2, vm.draft.seatsNeeded)
        assertEquals(SeatPreset.AnySeat, vm.selectedPreset())
        assertNull(vm.pref().pickedSeatIds)
        assertEquals("the pill says how many seats were cleared", 5, vm.state.value.cleared!!.marks.size)
    }

    @Test fun clearKeepsTouchedNeeded() = runTest(UnconfinedTestDispatcher()) {
        val vm = onSeats()
        vm.paint((1..8).map { "G$it" }.toSet(), true)
        vm.setSeatsNeeded(4)
        vm.clearMarks()
        assertTrue(vm.marked.isEmpty())
        assertEquals(4, vm.draft.seatsNeeded); assertTrue(vm.draft.neededTouched)
    }

    @Test fun clearWithNothingMarkedDoesNothing() = runTest(UnconfinedTestDispatcher()) {
        val vm = onSeats()
        vm.clearMarks()
        assertNull(vm.state.value.cleared)
        assertEquals(2, vm.draft.seatsNeeded)
    }

    @Test fun undoRestoresMarksPresetAndNeeded() = runTest(UnconfinedTestDispatcher()) {
        val vm = onSeats()
        // a lit preset, N following it
        vm.applyPreset(SeatPreset.Category("PLATINUM"))
        val marks = vm.marked; assertEquals(6, vm.draft.seatsNeeded)
        vm.clearMarks()
        assertEquals(2, vm.draft.seatsNeeded)
        vm.undoClear()
        assertEquals(marks, vm.marked)
        assertEquals(SeatPreset.Category("PLATINUM"), vm.selectedPreset())
        assertEquals(6, vm.draft.seatsNeeded); assertFalse(vm.draft.neededTouched)
        assertNull("undone: the pill is gone", vm.state.value.cleared)
        // hand marks and a touched stepper come back exactly
        vm.applyPreset(SeatPreset.AnySeat)
        vm.toggleSeat("G10"); vm.toggleSeat("G11"); vm.toggleSeat("G12")
        vm.setSeatsNeeded(2)
        vm.clearMarks(); vm.undoClear()
        assertEquals(setOf("G10", "G11", "G12"), vm.marked)
        assertEquals(2, vm.draft.seatsNeeded); assertTrue(vm.draft.neededTouched)
        assertEquals(2, vm.pref().count)
        vm.undoClear()   // nothing left to undo
        assertEquals(setOf("G10", "G11", "G12"), vm.marked)
    }

    @Test fun undoDismissedByNewMark() = runTest(UnconfinedTestDispatcher()) {
        val actions = listOf<(CreateViewModel) -> Unit>(
            { it.toggleSeat("H1") }, { it.paint(setOf("H1", "H2"), true) }, { it.toggleRow(0) }, { it.applyPreset(SeatPreset.Centre) },
            { it.chooseShow(show("A", "20251213", "S9")) }, { it.next() }, { it.back() },
        )
        for (act in actions) {
            val vm = onSeats()
            vm.paint(setOf("G10", "G11", "G12"), true)
            vm.clearMarks()
            assertTrue(vm.state.value.cleared != null)
            act(vm)
            assertNull("a new mark or a step change dismisses the undo", vm.state.value.cleared)
            vm.undoClear()
            assertFalse("and there is nothing to undo any more", vm.marked.containsAll(setOf("G10", "G11", "G12")))
        }
    }

    @Test fun aTapOnAnySeatAfterClearIsNotANewMark() = runTest(UnconfinedTestDispatcher()) {
        val vm = onSeats()
        vm.paint(setOf("G10", "G11"), true); vm.clearMarks()
        vm.applyPreset(SeatPreset.AnySeat)   // nothing marked before, nothing after: the undo is still good
        assertEquals(setOf("G10", "G11"), vm.state.value.cleared!!.marks)
        vm.undoClear()
        assertEquals(setOf("G10", "G11"), vm.marked)
    }

    @Test fun dismissingTheUndoKeepsTheClear() = runTest(UnconfinedTestDispatcher()) {
        val vm = onSeats()
        vm.paint(setOf("G10", "G11"), true)
        vm.clearMarks(); vm.dismissUndo()
        assertNull(vm.state.value.cleared); assertTrue(vm.marked.isEmpty())
    }

    @Test fun neededFollowsMarksUntilTouched() = runTest(UnconfinedTestDispatcher()) {
        val vm = onSeats()
        assertEquals(2, vm.draft.seatsNeeded)
        vm.paint(setOf("G10", "G11"), true)
        assertEquals(2, vm.draft.seatsNeeded); assertFalse(vm.draft.neededTouched)
        vm.toggleSeat("G12")
        assertEquals(3, vm.draft.seatsNeeded)
        vm.toggleSeat("G12"); vm.toggleSeat("G11")
        assertEquals(1, vm.draft.seatsNeeded)
        vm.toggleSeat("G10")
        assertEquals("nothing marked: back to the default", 2, vm.draft.seatsNeeded)
        vm.applyPreset(SeatPreset.AnySeat)
        assertEquals("Any seat on an empty map changes nothing", 2, vm.draft.seatsNeeded)
        vm.paint(setOf("G10", "G11"), true); vm.toggleSeat("G11")
        vm.paint((1..14).map { "H$it" }.toSet(), true)
        assertEquals(6, vm.draft.seatsNeeded)   // 15 marked, N is capped at 6
        vm.setSeatsNeeded(3)
        assertTrue(vm.draft.neededTouched); assertEquals(3, vm.draft.seatsNeeded)
        vm.paint((1..10).map { "J$it" }.toSet(), true); vm.toggleSeat("K1")
        assertEquals("after the stepper N stays where the user put it", 3, vm.draft.seatsNeeded)
        vm.paint(vm.marked, false)
        assertEquals(3, vm.draft.seatsNeeded)
        vm.applyPreset(SeatPreset.Centre); vm.toggleRow(vm.rowIndex("G"))
        assertEquals(3, vm.draft.seatsNeeded)
    }

    @Test fun neededIsClampedToTheStepperRange() = runTest(UnconfinedTestDispatcher()) {
        val vm = onSeats()
        vm.setSeatsNeeded(0); assertEquals(1, vm.draft.seatsNeeded)
        vm.setSeatsNeeded(9); assertEquals(6, vm.draft.seatsNeeded)
    }

    @Test fun markedSetUncapped() = runTest(UnconfinedTestDispatcher()) {
        val vm = onSeats()
        val ids = (1..40).map { "G$it" }.toSet()
        vm.paint(ids, true)
        assertEquals(40, vm.marked.size)
        assertEquals(ids, vm.pref().pickedSeatIds)
        assertEquals("N is still capped", 6, vm.pref().count)
        vm.toggleSeat("H1")
        assertEquals(41, vm.marked.size)
    }

    @Test fun paintErasesWhatItIsToldTo() = runTest(UnconfinedTestDispatcher()) {
        val vm = onSeats()
        vm.paint(setOf("G10", "G11", "G12"), true)
        vm.paint(setOf("G11", "G99"), false)
        assertEquals(setOf("G10", "G12"), vm.marked)
        vm.paint(emptySet(), true)
        assertEquals(setOf("G10", "G12"), vm.marked)
    }

    @Test fun exactPicksMeanAll() = runTest(UnconfinedTestDispatcher()) {
        val vm = onSeats()
        vm.toggleSeat("G10"); vm.toggleSeat("G11")
        assertEquals(2, vm.pref().count)
        assertEquals(setOf("G10", "G11"), vm.pref().pickedSeatIds)
        vm.toggleSeat("G12")                  // a third pick: all three must be free
        assertEquals(3, vm.pref().count)
        vm.setSeatsNeeded(2)                  // lowered by the user: any 2 of the 3
        assertEquals(2, vm.pref().count); assertEquals(3, vm.pref().pickedSeatIds!!.size)
        vm.toggleSeat("G10"); vm.toggleSeat("G11"); vm.toggleSeat("G12")
        assertNull("nothing marked means any seat", vm.pref().pickedSeatIds)
    }

    @Test fun neededNeverAsksForMoreSeatsThanAreMarked() = runTest(UnconfinedTestDispatcher()) {
        val vm = onSeats()
        vm.toggleSeat("G10")
        vm.setSeatsNeeded(4)
        assertEquals("the stepper value is kept", 4, vm.draft.seatsNeeded)
        assertEquals("but one marked seat can only ever give one", 1, vm.pref().count)
        vm.paint(setOf("G11", "G12", "G13", "G14"), true)
        assertEquals(4, vm.pref().count)
        vm.paint(vm.marked, false)
        assertEquals("no marks: the stepper is the whole story", 4, vm.pref().count)
    }

    @Test fun presetReplacesMarks() = runTest(UnconfinedTestDispatcher()) {
        val b = FakeBackend().apply { layout = alucLayout }
        val vm = onSeats(b)
        val l = b.layout
        vm.toggleSeat("A1")
        vm.applyPreset(SeatPreset.Centre)
        assertEquals(SeatSelection.presetCentre(l, true), vm.marked)
        assertTrue("A1 is not in the centre, so it was replaced", "A1" !in vm.marked)
        assertFalse(vm.draft.centre); assertNull(vm.draft.rows); assertNull(vm.draft.category)   // the area is the marked set, no flags
        vm.applyPreset(SeatPreset.Rows("G", "K"))
        assertEquals(SeatSelection.presetRows(l, "G", "K", true), vm.marked)
        vm.applyPreset(SeatPreset.Category("PLATINUM"))
        assertEquals(SeatSelection.presetCategory(l, "PLATINUM", true), vm.marked)
        assertEquals(6, vm.draft.seatsNeeded)
        vm.applyPreset(SeatPreset.AnySeat)
        assertTrue("Any seat clears", vm.marked.isEmpty())
        assertNull(vm.pref().pickedSeatIds)
    }

    @Test fun toggleRowUnmarksFullRow() = runTest(UnconfinedTestDispatcher()) {
        val vm = onSeats()
        val g = vm.rowIndex("G")
        val row = SeatSelection.row(vm.state.value.layout!!, g)
        vm.toggleRow(g)
        assertEquals(row, vm.marked)
        assertTrue("an aisle entry is never marked", "G0" !in vm.marked)
        vm.toggleRow(g)
        assertTrue(vm.marked.isEmpty())
        vm.toggleSeat(row.first())            // part of the row: the tap completes it
        vm.toggleRow(g)
        assertEquals(row, vm.marked)
        vm.toggleSeat("H5"); vm.toggleRow(g)  // other marks are left alone
        assertEquals(setOf("H5"), vm.marked)
        vm.toggleRow(-1); vm.toggleRow(99)
        assertEquals(setOf("H5"), vm.marked)
    }

    @Test fun selectedPresetIsTheOneWhoseAreaEqualsTheMarks() = runTest(UnconfinedTestDispatcher()) {
        val vm = onSeats()
        assertEquals(SeatPreset.AnySeat, vm.selectedPreset())
        vm.applyPreset(SeatPreset.Centre)
        assertEquals(SeatPreset.Centre, vm.selectedPreset())
        val extra = vm.state.value.layout!!.rows.first().seats.first { !it.isGap }.id
        vm.toggleSeat(extra)
        assertNull("centre plus one seat is no preset", vm.selectedPreset())
        vm.applyPreset(SeatPreset.Rows("G", "K"))
        assertEquals(SeatPreset.Rows("G", "K"), vm.selectedPreset())
        vm.paint(vm.marked, false); vm.toggleRow(vm.rowIndex("G")); vm.toggleRow(vm.rowIndex("H"))
        assertEquals("rows marked by hand read as that range", SeatPreset.Rows("G", "H"), vm.selectedPreset())
        vm.applyPreset(SeatPreset.Category("GOLD"))
        assertEquals(SeatPreset.Category("GOLD"), vm.selectedPreset())
        vm.applyPreset(SeatPreset.Category("PLATINUM"))   // the same seats as row A: the chip that was tapped stays the selected one
        assertEquals(SeatPreset.Category("PLATINUM"), vm.selectedPreset())
        vm.paint(vm.marked, false)
        assertEquals(SeatPreset.AnySeat, vm.selectedPreset())
    }

    @Test fun showChangeDropsMarksAndTheFollowingNeeded() = runTest(UnconfinedTestDispatcher()) {
        val vm = onSeats()
        vm.paint(setOf("G10", "G11", "G12", "G13", "G14"), true)
        assertEquals(5, vm.draft.seatsNeeded)
        vm.chooseShow(show("A", "20251213", "S2"))
        assertTrue(vm.marked.isEmpty()); assertNull(vm.state.value.layout)
        assertEquals("untouched N goes back to its default", 2, vm.draft.seatsNeeded)
        vm.setSeatsNeeded(4); vm.chooseShow(show("A", "20251213", "S3"))
        assertEquals("a touched N stays", 4, vm.draft.seatsNeeded)
    }

    // ---- Seats without a map (any show, or a layout that did not load) ----

    @Test fun presetsSetFlagsWithoutAMap() = runTest(UnconfinedTestDispatcher()) {
        val vm = vm(FakeBackend())
        vm.selectMovie(MOVIE); vm.toggleTheatre("A"); vm.toggleDate(SAT)
        assertEquals(SeatPreset.AnySeat, vm.selectedPreset())
        vm.applyPreset(SeatPreset.Centre)
        assertTrue(vm.draft.centre); assertEquals(SeatPreset.Centre, vm.selectedPreset()); assertTrue(vm.pref().centre)
        vm.applyPreset(SeatPreset.Rows("G", "K"))
        assertFalse("a preset replaces the one before", vm.draft.centre)
        assertEquals(RowRange("G", "K"), vm.pref().rows); assertEquals(SeatPreset.Rows("G", "K"), vm.selectedPreset())
        vm.applyPreset(SeatPreset.Category("Recliner"))
        assertNull(vm.draft.rows); assertEquals("Recliner", vm.pref().category)
        vm.applyPreset(SeatPreset.AnySeat)
        assertFalse(vm.draft.centre); assertNull(vm.draft.rows); assertNull(vm.draft.category)
        assertTrue(vm.marked.isEmpty())
        vm.toggleSeat("G10")                  // nothing to mark on without a show
        assertTrue(vm.marked.isEmpty())
    }

    @Test fun soldOutShowSetsLayoutSoldOutNotFailed() = runTest(UnconfinedTestDispatcher()) {
        val vm = onSeats(FakeBackend().apply { soldOutLayout = true })
        assertTrue(vm.state.value.layoutSoldOut); assertFalse(vm.state.value.layoutFailed); assertNull(vm.state.value.layout)
    }

    @Test fun layoutFailureLeavesTheChipsOnTheFlags() = runTest(UnconfinedTestDispatcher()) {
        val vm = onSeats(FakeBackend().apply { failLayout = true })
        assertTrue(vm.state.value.layoutFailed)
        vm.applyPreset(SeatPreset.Centre)
        assertTrue(vm.draft.centre); assertTrue(vm.marked.isEmpty()); assertTrue(vm.pref().centre)
    }

    @Test fun flagsBecomeMarksWhenTheMapArrives() = runTest(UnconfinedTestDispatcher()) {
        val b = FakeBackend().apply { layout = alucLayout }
        val vm = vm(b)
        vm.selectMovie(MOVIE); vm.toggleTheatre("A"); vm.toggleDate(SAT)
        vm.applyPreset(SeatPreset.Rows("G", "K"))           // picked while "Any matching show"
        vm.chooseShow(show("A", "20251213", "S1"))
        vm.next(); vm.next(); vm.next()
        assertEquals(SeatSelection.presetRows(b.layout, "G", "K", true), vm.marked)
        assertNull("the flag is now the marked area", vm.draft.rows)
        assertEquals(SeatPreset.Rows("G", "K"), vm.selectedPreset())
    }

    private val brkhLayout get() = SeatLayoutCodec.parse(javaClass.getResource("/fixtures/seatlayout-BRKH-12864.decrypted.txt")!!.readText().trimEnd('\n', '\r'))

    @Test fun lettersPickedWithoutAMapBecomeEveryClassesRowsWhenTheMapArrives() = runTest(UnconfinedTestDispatcher()) {
        val b = FakeBackend().apply { layout = brkhLayout }   // letters restart per class: rows are "Maharaja Circle · C" and so on
        val vm = vm(b)
        vm.selectMovie(MOVIE); vm.toggleTheatre("A"); vm.toggleDate(SAT)
        vm.applyPreset(SeatPreset.Rows("C", "E"))           // picked while "Any matching show": plain letters
        vm.chooseShow(show("A", "20251213", "S1"))
        vm.next(); vm.next(); vm.next()
        val expected = b.layout.rows.filter { it.label in setOf("C", "D", "E") }.flatMap { r -> r.seats.filter { !it.isGap }.map { it.id } }.toSet()
        assertEquals(278, expected.size)
        assertEquals("rows C-E of every class, not an empty set (= any seat)", expected, vm.marked)
        assertNull(vm.draft.rows)
        assertEquals(expected, vm.pref().pickedSeatIds)
    }

    @Test fun aRangeThatResolvesNothingStaysARangeWhenTheMapArrives() = runTest(UnconfinedTestDispatcher()) {
        val b = FakeBackend().apply { layout = alucLayout }   // rows A..S
        val vm = vm(b)
        vm.selectMovie(MOVIE); vm.toggleTheatre("A"); vm.toggleDate(SAT)
        vm.applyPreset(SeatPreset.Rows("U", "Z"))
        vm.chooseShow(show("A", "20251213", "S1"))
        vm.next(); vm.next(); vm.next()
        assertTrue("an empty marked set would mean any seat", vm.marked.isEmpty())
        assertEquals(RowRange("U", "Z"), vm.draft.rows)
        assertEquals(RowRange("U", "Z"), vm.pref().rows)
        assertNull(vm.pref().pickedSeatIds)
    }

    // ---- Review: seats that are open right now (design 5.4.1, "ring only on newly opened seats") ----

    private fun kotlinx.coroutines.test.TestScope.atReview(b: FakeBackend, vararg marks: String, needed: Int? = null, together: Boolean = false): CreateViewModel {
        val vm = vm(b)
        vm.selectMovie(MOVIE); vm.toggleTheatre("A"); vm.toggleDate(SAT)
        vm.chooseShow(show("A", "20251213", "S1"))
        vm.next(); vm.next(); vm.next()
        marks.forEach { vm.toggleSeat(it) }
        needed?.let { vm.setSeatsNeeded(it) }
        if (together) vm.toggleTogether()
        assertTrue(vm.next())
        assertEquals(Step.REVIEW, vm.state.value.step)
        return vm
    }

    // ---- goToStep: Review's edit chips ----

    @Test fun goToStepJumpsBackFromReviewToEachEarlierStepAndKeepsTheDraft() = runTest(UnconfinedTestDispatcher()) {
        for (target in listOf(Step.MOVIE, Step.THEATRES, Step.SHOW, Step.SEATS)) {
            val vm = atReview(FakeBackend().apply { layout = rowG(setOf("G10", "G11", "G12")) }, "G10", "G11")
            assertNotNull(vm.state.value.reviewOpen)
            val draft = vm.state.value.draft
            vm.goToStep(target)
            val s = vm.state.value
            assertEquals(target, s.step)
            assertEquals(ReviewCheck.Idle, s.review); assertNull(s.reviewOpen); assertNull(s.cleared)
            assertEquals(draft, s.draft)
        }
    }

    @Test fun goToStepForwardOrToTheSameStepDoesNothing() = runTest(UnconfinedTestDispatcher()) {
        val vm = atReview(FakeBackend().apply { layout = rowG(setOf("G10", "G11")) }, "G10")
        val atReview = vm.state.value
        vm.goToStep(Step.REVIEW)
        assertEquals(atReview, vm.state.value)
        vm.goToStep(Step.SEATS)
        val atSeats = vm.state.value
        vm.goToStep(Step.SEATS); vm.goToStep(Step.REVIEW)
        assertEquals(atSeats, vm.state.value)
    }

    @Test fun goToStepCancelsTheReviewCheckInFlight() = runTest(UnconfinedTestDispatcher()) {
        val b = FakeBackend().apply { layout = rowG(setOf("G10", "G11")) }
        val vm = vm(b)
        vm.selectMovie(MOVIE); vm.toggleTheatre("A"); vm.toggleDate(SAT)
        vm.chooseShow(show("A", "20251213", "S1"))
        vm.next(); vm.next(); vm.next()
        vm.toggleSeat("G10")
        val gate = kotlinx.coroutines.CompletableDeferred<Unit>().also { b.layoutGate = it }
        assertTrue(vm.next())
        assertEquals(Step.REVIEW, vm.state.value.step)
        assertEquals(ReviewCheck.Live(1), vm.state.value.review)   // the look at the seats is still waiting on the gate
        vm.goToStep(Step.SEATS)
        gate.complete(Unit)
        assertEquals(Step.SEATS, vm.state.value.step)
        assertEquals(ReviewCheck.Idle, vm.state.value.review)
        assertNull("the cancelled look never lands", vm.state.value.reviewOpen)
    }

    @Test fun reviewShowsOpenRightNow() = runTest(UnconfinedTestDispatcher()) {
        val b = FakeBackend().apply { layout = rowG(setOf("G10", "G11", "G12")) }
        val vm = atReview(b, "G10", "G11")
        assertEquals(ReviewCheck.Live(1), vm.state.value.review)
        assertEquals(OpenNow.Marked(listOf("G10", "G11")), vm.state.value.reviewOpen)
    }

    @Test fun reviewNamesOnlyTheMarkedSeatsThatAreFreeInReadingOrder() = runTest(UnconfinedTestDispatcher()) {
        val b = FakeBackend().apply { layout = rowG(setOf("G10", "G2", "G12")) }
        val vm = atReview(b, "G12", "G10", "G11", "G2", needed = 2)   // G11 is booked; any 2 of the 4 marked seats
        assertEquals(OpenNow.Marked(listOf("G2", "G10", "G12")), vm.state.value.reviewOpen)
    }

    @Test fun reviewOpenLineOnlyWhenOpenSeatsSatisfyMatch() = runTest(UnconfinedTestDispatcher()) {
        // N = 2 Together: G10 is free but G11 is held, so booking G10 alone is not what the alert is for.
        assertNull(atReview(FakeBackend().apply { layout = rowG(setOf("G10")) }, "G10", "G11", together = true).state.value.reviewOpen)
        // Both free and adjacent: that is the match, so Review says so.
        assertEquals(
            OpenNow.Marked(listOf("G10", "G11")),
            atReview(FakeBackend().apply { layout = rowG(setOf("G10", "G11")) }, "G10", "G11", together = true).state.value.reviewOpen,
        )
        // Free but not adjacent (G11 is between them) does not satisfy Together; without Together the same two seats do.
        assertNull(atReview(FakeBackend().apply { layout = rowG(setOf("G10", "G12")) }, "G10", "G11", "G12", needed = 2, together = true).state.value.reviewOpen)
        assertEquals(
            OpenNow.Marked(listOf("G10", "G12")),
            atReview(FakeBackend().apply { layout = rowG(setOf("G10", "G12")) }, "G10", "G11", "G12", needed = 2).state.value.reviewOpen,
        )
        // One free seat of the three marked is not enough for N = 2.
        assertNull(atReview(FakeBackend().apply { layout = rowG(setOf("G10")) }, "G10", "G11", "G12", needed = 2).state.value.reviewOpen)
    }

    @Test fun reviewSaysNothingWhenTheMarkedSeatsAreHeld() = runTest(UnconfinedTestDispatcher()) {
        val b = FakeBackend().apply { layout = rowG(setOf("G1", "G2")) }   // free seats exist, but not the marked ones
        assertNull(atReview(b, "G10", "G11").state.value.reviewOpen)
    }

    @Test fun reviewSaysSeatsAreOpenForAnAnySeatAlert() = runTest(UnconfinedTestDispatcher()) {
        // Seats needed is 2 (Together is off): two free seats are a match.
        assertEquals(OpenNow.AnySeat, atReview(FakeBackend().apply { layout = rowG(setOf("G3", "G4")) }).state.value.reviewOpen)
        assertNull("one free seat is not two", atReview(FakeBackend().apply { layout = rowG(setOf("G3")) }).state.value.reviewOpen)
        assertNull(atReview(FakeBackend().apply { layout = rowG(emptySet()) }).state.value.reviewOpen)
    }

    @Test fun reviewChecksTheSeatsAgainRightNow() = runTest(UnconfinedTestDispatcher()) {
        val b = FakeBackend().apply { layout = rowG(emptySet()) }   // held when the Seats step loaded the map
        val vm = vm(b)
        vm.selectMovie(MOVIE); vm.toggleTheatre("A"); vm.toggleDate(SAT)
        vm.chooseShow(show("A", "20251213", "S1"))
        vm.next(); vm.next(); vm.next()
        vm.toggleSeat("G10")
        b.layout = rowG(setOf("G10"))   // released while the user was thinking
        vm.next()
        assertEquals(OpenNow.Marked(listOf("G10")), vm.state.value.reviewOpen)
    }

    @Test fun reviewFallsBackOnTheLoadedMapWhenTheCheckFails() = runTest(UnconfinedTestDispatcher()) {
        val b = FakeBackend().apply { layout = rowG(setOf("G10")) }
        val vm = vm(b)
        vm.selectMovie(MOVIE); vm.toggleTheatre("A"); vm.toggleDate(SAT)
        vm.chooseShow(show("A", "20251213", "S1"))
        vm.next(); vm.next(); vm.next()
        vm.toggleSeat("G10")
        b.failLayout = true
        vm.next()
        assertEquals(OpenNow.Marked(listOf("G10")), vm.state.value.reviewOpen)
        vm.back()
        assertNull("leaving Review forgets the result", vm.state.value.reviewOpen)
    }

    @Test fun reviewHasNoOpenLineWithoutSeatWatchingOrWithoutAShow() = runTest(UnconfinedTestDispatcher()) {
        val b = FakeBackend().apply { layout = rowG(setOf("G10")) }
        val vm = vm(b)
        vm.selectMovie(MOVIE); vm.toggleTheatre("A"); vm.toggleDate(SAT)
        vm.chooseShow(show("A", "20251213", "S1"))
        vm.next(); vm.next(); vm.next()
        vm.toggleSeat("G10"); vm.setWatchSeats(false)
        vm.next()
        assertNull(vm.state.value.reviewOpen)

        val noShow = vm(b)
        noShow.selectMovie(MOVIE); noShow.toggleTheatre("A"); noShow.toggleDate(SAT)
        noShow.next(); noShow.next(); noShow.next(); noShow.next()
        assertEquals(Step.REVIEW, noShow.state.value.step)
        assertNull(noShow.state.value.reviewOpen)
    }

    @Test fun reviewOpenLineNamesSixSeatsThenTheRest() {
        assertEquals("G10, G11 are open right now — book them on BookMyShow", reviewOpenValue(OpenNow.Marked(listOf("G10", "G11"))))
        assertEquals("G10 is open right now — book it on BookMyShow", reviewOpenValue(OpenNow.Marked(listOf("G10"))))
        val six = (1..6).map { "G$it" }
        assertEquals("G1, G2, G3, G4, G5, G6 are open right now — book them on BookMyShow", reviewOpenValue(OpenNow.Marked(six)))
        assertEquals("G1, G2, G3, G4, G5, G6 +1 are open right now — book them on BookMyShow", reviewOpenValue(OpenNow.Marked(six + "G7")))
        assertEquals("G1, G2, G3, G4, G5, G6 +9 are open right now — book them on BookMyShow", reviewOpenValue(OpenNow.Marked(six + (7..15).map { "G$it" })))
        assertEquals("Seats are open right now — book them on BookMyShow", reviewOpenValue(OpenNow.AnySeat))
    }

    private val endedSpec = AlertSpec(
        "hyderabad", "HYD", "monsoon", "Monsoon Static", "G1", "DOLBY CINEMA", setOf("Telugu"), listOf("A", "B"), listOf("20251213", "20251214"),
        listOf(TimeChips.EVENING, TimeWindow(LocalTime.of(18, 0), LocalTime.of(21, 0))), null,
        app.seatcue.core.model.SeatPreference(3, true, RowRange("D", "H"), true, "Gold", null, true, includeAccessible = true), "ET00100",
    )

    @Test fun emptyDraftHasNoChoices() { assertFalse(Draft().hasChoices); assertFalse(Draft(city = CITY).hasChoices) }
    @Test fun movieOnlyHasChoices() {
        assertTrue(Draft(movie = Movie("ET1", "G1", "Monsoon", null), movieQuery = "Monsoon").hasChoices)
        assertTrue(Draft(movieQuery = "monsoon").hasChoices)
        assertFalse("a query with no letter or digit is not a movie", Draft(movieQuery = "?!").hasChoices)
    }
    @Test fun dateOnlyHasChoices() { assertTrue(Draft(dates = setOf(SAT)).hasChoices) }
    @Test fun seatFieldsCountAsChoices() {
        assertTrue(Draft(together = true).hasChoices); assertTrue(Draft(seatsNeeded = 3).hasChoices); assertTrue(Draft(watchSeats = false).hasChoices)
        assertTrue(Draft(pickedSeatIds = setOf("G1")).hasChoices); assertTrue(Draft(category = "Gold").hasChoices)
    }
    @Test fun watchAgainDraftHasChoices() = runTest(UnconfinedTestDispatcher()) {
        val vm = vm(FakeBackend())
        vm.prefill(endedSpec)
        assertTrue(vm.draft.hasChoices)
    }

    @Test fun watchAgainPrefillsCreateWithoutDates() = runTest(UnconfinedTestDispatcher()) {
        val b = FakeBackend()
        val vm = vm(b)
        vm.prefill(endedSpec)
        val d = vm.draft
        assertEquals("ET00100", d.movie?.eventCode); assertEquals("Monsoon Static", d.title)
        assertEquals(listOf("A", "B"), d.theatres.map { it.code })
        assertEquals("DOLBY CINEMA", d.format); assertEquals(setOf("Telugu"), d.languages)
        assertEquals(endedSpec.windows, d.windows)
        assertEquals(emptySet<LocalDate>(), d.dates); assertNull(d.fixedShow)
        assertEquals(3, d.seatsNow); assertTrue(d.together); assertTrue(d.centre); assertEquals(RowRange("D", "H"), d.rows); assertEquals("Gold", d.category)
        assertTrue(d.includeAccessible); assertTrue(d.watchSeats)
        assertEquals(Step.THEATRES, vm.state.value.step)
        assertNull("no dates yet: it cannot be saved", d.toSpec())
        vm.toggleDate(SAT)
        assertEquals(listOf("20251213"), vm.draft.toSpec()!!.dates)
        // Create writes the movie's title as the query, as it does for a movie picked from the list.
        assertEquals(endedSpec.copy(dates = listOf("20251213"), movieQuery = "Monsoon Static"), vm.draft.toSpec())
    }

    @Test fun prefillWaitsForTheTheatreListAndKeepsOnlyKnownTheatres() = runTest(UnconfinedTestDispatcher()) {
        val b = FakeBackend()
        val vm = vm(b)
        vm.prefill(endedSpec.copy(venueCodes = listOf("A", "GONE")))
        assertEquals(listOf("A"), vm.draft.theatres.map { it.code })
        assertEquals("the movie's languages are loaded for the chips", listOf("Telugu", "Hindi"), vm.state.value.editionLanguages)
    }

    @Test fun watchAgainInAnotherCityShowsItsDisplayName() = runTest(UnconfinedTestDispatcher()) {
        val vm = vm(FakeBackend())
        vm.prefill(endedSpec.copy(city = "mumbai", regionCode = "MUMBAI"))
        assertEquals(City("Mumbai", "mumbai", "MUMBAI"), vm.draft.city)
    }

    @Test fun watchAgainInAnUnlistedCityFallsBackToTheSlug() = runTest(UnconfinedTestDispatcher()) {
        val vm = vm(FakeBackend().apply { failCities = true })
        vm.prefill(endedSpec.copy(city = "pune", regionCode = "PUNE"))
        assertEquals(City("pune", "pune", "PUNE"), vm.draft.city)
    }

    @Test fun prefillOnlyHappensOnce() = runTest(UnconfinedTestDispatcher()) {
        val vm = vm(FakeBackend())
        vm.prefill(endedSpec)
        vm.toggleDate(SAT)
        vm.prefill(endedSpec)
        assertEquals(setOf(SAT), vm.draft.dates)
    }

    @Test fun prefillOfATypedMovieKeepsTheQuery() = runTest(UnconfinedTestDispatcher()) {
        val vm = vm(FakeBackend())
        vm.prefill(endedSpec.copy(eventCode = null, eventGroup = null, movieQuery = "monsoon", movieTitle = "monsoon"))
        assertNull(vm.draft.movie); assertEquals("monsoon", vm.draft.title); assertEquals(Step.THEATRES, vm.state.value.step)
    }
}
