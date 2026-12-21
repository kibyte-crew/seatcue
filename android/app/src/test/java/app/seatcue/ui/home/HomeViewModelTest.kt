package app.seatcue.ui.home

import app.seatcue.core.bms.PosterArt
import app.seatcue.core.model.AlertStatus
import java.time.LocalDateTime
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class HomeViewModelTest {
    @Before fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())
    @After fun tearDown() = Dispatchers.resetMain()

    private fun build(vararg alerts: app.seatcue.data.AlertView, atRisk: Boolean = false) = buildHomeState(alerts.toList(), atRisk, NOW)

    @Test fun matchTakesSpotlight() {
        val s = build(
            alertView(1, AlertStatus.FAILING), alertView(2, AlertStatus.MATCH_FOUND, matchAt = NOW - 5_000),
            alertView(3, AlertStatus.MATCH_FOUND, matchAt = NOW - 60_000), alertView(4),
        )
        assertEquals(2L, s.spotlight!!.id)                       // the newest match
        assertEquals(listOf(4L, 3L, 1L), s.others.map { it.id })  // everything else, newest first
    }

    @Test fun failingBeatsWatching() {
        val s = build(alertView(1), alertView(2, nextShow = LocalDateTime.of(2099, 1, 1, 9, 0)), alertView(3, AlertStatus.FAILING))
        assertEquals(3L, s.spotlight!!.id)
        assertEquals(4L, build(alertView(4, AlertStatus.STOPPED), alertView(5)).spotlight!!.id)
    }

    @Test fun soonestShowThenNewest() {
        val s = build(
            alertView(1, nextShow = LocalDateTime.of(2099, 1, 2, 9, 0)), alertView(2, nextShow = LocalDateTime.of(2099, 1, 1, 9, 0)), alertView(3),
        )
        assertEquals(2L, s.spotlight!!.id)
        assertEquals(3L, build(alertView(1), alertView(3), alertView(2)).spotlight!!.id)
    }

    @Test fun endedAndPausedAlertsAreNotUrgent() {
        // An ended alert keeps its last stored status; it must not win as a match or a failure.
        val s = build(alertView(1, AlertStatus.MATCH_FOUND, matchAt = NOW, endedAt = NOW), alertView(2, AlertStatus.FAILING, paused = true), alertView(3))
        assertEquals(3L, s.spotlight!!.id)
    }

    @Test fun subtitleCountsFailing() {
        assertEquals("3 alerts · all healthy", build(alertView(1), alertView(2), alertView(3)).subtitle)
        val s = build(alertView(1), alertView(2, AlertStatus.FAILING), alertView(3))
        assertEquals("3 alerts · 1 failing", s.subtitle)
        assertEquals(1, s.failing)
        assertEquals("1 alert · all healthy", build(alertView(1)).subtitle)
    }

    @Test fun allEndedSaysNoneWatching() {
        val s = build(*(1L..5L).map { alertView(it, endedAt = NOW) }.toTypedArray())
        assertEquals("5 alerts · none watching", s.subtitle)
        assertNull(s.spotlight)
        assertEquals("All your alerts have ended. Watch one again or create a new alert.", s.calm!!.body)
        assertEquals("Ended", s.gridLabel)
        assertEquals(listOf(5L, 4L, 3L, 2L, 1L), s.others.map { it.id })
    }

    @Test fun noneWatchingKeepsSetupIssueInSubtitle() {
        val s = buildHomeState((1L..5L).map { alertView(it, endedAt = NOW) }, true, NOW, listOf("Battery restricted"))
        assertEquals("5 alerts · none watching · 1 issue", s.subtitle)
    }

    @Test fun pausedAndEndedBody() {
        val s = build(alertView(1, paused = true), alertView(2, endedAt = NOW))
        assertEquals("2 alerts · none watching", s.subtitle)
        assertEquals("Your alerts are paused or have ended. Resume one or create a new alert.", s.calm!!.body)
        assertEquals("Your alerts", s.gridLabel)
    }

    @Test fun oneActiveWithTwoEndedSaysHowManyAreWatching() {
        val s = build(alertView(1, endedAt = NOW), alertView(2), alertView(3, endedAt = NOW))
        assertEquals("3 alerts · 1 watching · 2 ended", s.subtitle)
        assertEquals(2L, s.spotlight!!.id)
        assertNull(s.calm); assertNull(s.gridLabel)
    }

    @Test fun noAlertsUnchanged() {
        val s = build()
        assertEquals("", s.subtitle); assertNull(s.calm); assertNull(s.gridLabel)
    }

    @Test fun emptyHasNoSpotlight() {
        val s = build()
        assertNull(s.spotlight); assertTrue(s.others.isEmpty()); assertFalse(s.loading)
    }

    @Test fun stateStartsLoadingThenFollowsAlertsAndSetup() = runTest(UnconfinedTestDispatcher()) {
        val alerts = MutableSharedFlow<List<app.seatcue.data.AlertView>>(replay = 1)
        val risky = MutableStateFlow(false)
        val vm = HomeViewModel(alerts, setupItems = { listOf(SetupItemFixture.battery(ok = !risky.value)) }, posterFor = { null }, now = { NOW }, pauseAlert = { _, _ -> }, deleteAlert = {})
        backgroundScope.launch { vm.state.collect {} }
        assertTrue(vm.state.value.loading)
        alerts.emit(listOf(alertView(1)))
        assertFalse(vm.state.value.loading)
        assertEquals(1L, vm.state.value.spotlight!!.id)
        assertFalse(vm.state.value.atRisk)
        risky.value = true; vm.refreshSetup()
        assertTrue(vm.state.value.atRisk)
    }

    @Test fun postersThatArriveOutOfOrderAreAllKept() = runTest(UnconfinedTestDispatcher()) {
        val d1 = kotlinx.coroutines.CompletableDeferred<PosterArt?>()
        val d2 = kotlinx.coroutines.CompletableDeferred<PosterArt?>()
        val a1 = alertView(1).let { it.copy(spec = it.spec.copy(eventCode = "ET1")) }
        val a2 = alertView(2).let { it.copy(spec = it.spec.copy(eventCode = "ET2")) }
        val vm = HomeViewModel(
            MutableStateFlow(listOf(a1, a2)), { emptyList() }, posterFor = { spec -> if (spec.eventCode == "ET1") d1.await() else d2.await() },
            now = { NOW }, pauseAlert = { _, _ -> }, deleteAlert = {},
        )
        backgroundScope.launch { vm.state.collect {} }
        // Both lookups are in flight; the second finishes first. The first must not wipe the second out when it lands.
        d2.complete(PosterArt(null, "http://p/2.jpg"))
        d1.complete(PosterArt(null, "http://p/1.jpg"))
        assertEquals(PosterArt(null, "http://p/1.jpg"), vm.posters.value["ET1"])
        assertEquals(PosterArt(null, "http://p/2.jpg"), vm.posters.value["ET2"])
    }

    @Test fun posterFailureIsRetriedLater() = runTest(UnconfinedTestDispatcher()) {
        val calls = mutableListOf<String?>()
        var clock = NOW
        var offline = true
        val alerts = MutableStateFlow<List<app.seatcue.data.AlertView>>(listOf(alertView(1), alertView(2)))
        val vm = HomeViewModel(
            alerts, { emptyList() }, posterFor = { calls += it.eventCode; if (offline) error("offline") else PosterArt(null, "http://p/1.jpg") },
            now = { clock }, pauseAlert = { _, _ -> }, deleteAlert = {},
        )
        backgroundScope.launch { vm.state.collect {} }
        assertEquals(listOf("ET1"), calls)                       // both alerts are for ET1: one lookup
        assertNull(vm.posters.value["ET1"])
        vm.onResume()
        assertEquals("no retry loop while offline", 1, calls.size)
        clock += HomeViewModel.POSTER_RETRY_MS + 1; offline = false
        vm.onResume()
        assertEquals(2, calls.size)
        assertEquals(PosterArt(null, "http://p/1.jpg"), vm.posters.value["ET1"])
        vm.onResume()
        assertEquals("a poster that loaded is not asked for again", 2, calls.size)
    }

    @Test fun deleteIsUndoableUntilTheWindowEnds() = runTest(UnconfinedTestDispatcher()) {
        val deleted = mutableListOf<Long>()
        val alerts = MutableStateFlow<List<app.seatcue.data.AlertView>>(listOf(alertView(1), alertView(2)))
        val vm = HomeViewModel(alerts, { emptyList() }, { null }, { NOW }, { _, _ -> }, { deleted += it })
        backgroundScope.launch { vm.state.collect {} }
        vm.delete(2)
        assertEquals(1, vm.state.value.total)                    // gone from the screen at once
        advanceTimeBy(HomeViewModel.UNDO_MS - 1)
        vm.undoDelete(2)
        advanceTimeBy(HomeViewModel.UNDO_MS * 2)
        assertEquals(2, vm.state.value.total); assertTrue(deleted.isEmpty())
        vm.delete(2)
        advanceTimeBy(HomeViewModel.UNDO_MS + 1)
        assertEquals(listOf(2L), deleted)
    }

    @Test fun subtitleCountsStoppedToo() {
        assertEquals("3 alerts · 1 stopped", build(alertView(1), alertView(2, AlertStatus.STOPPED), alertView(3)).subtitle)
        assertEquals("3 alerts · 1 failing · 1 stopped", build(alertView(1, AlertStatus.FAILING), alertView(2, AlertStatus.STOPPED), alertView(3)).subtitle)
    }

    private val hyd = app.seatcue.core.bms.City("Hyderabad", "hyderabad", "HYD")

    @Test fun cityListLoadsThenFailsThenRetries() = runTest(UnconfinedTestDispatcher()) {
        var fail = true
        val vm = HomeViewModel(
            MutableStateFlow(emptyList()), { emptyList() }, { null }, { NOW }, { _, _ -> }, {},
            loadCities = { if (fail) throw app.seatcue.core.model.TransientBmsException("offline") else listOf(hyd) },
        )
        assertTrue(vm.cityList.value is app.seatcue.ui.city.CityListState.Loading)
        vm.loadCities()
        assertTrue(vm.cityList.value is app.seatcue.ui.city.CityListState.Failed)
        fail = false
        vm.loadCities()
        assertEquals(app.seatcue.ui.city.CityListState.Ready(listOf(hyd)), vm.cityList.value)
    }

    @Test fun fatalFailureShowsItsMessage() = runTest(UnconfinedTestDispatcher()) {
        val vm = HomeViewModel(
            MutableStateFlow(emptyList()), { emptyList() }, { null }, { NOW }, { _, _ -> }, {},
            loadCities = { throw app.seatcue.core.model.FatalBmsException("unexpected response") },
        )
        vm.loadCities()
        assertEquals("unexpected response", (vm.cityList.value as app.seatcue.ui.city.CityListState.Failed).message)
    }

    @Test fun pickingACityStoresItAsDefault() = runTest(UnconfinedTestDispatcher()) {
        val saved = mutableListOf<app.seatcue.core.bms.City>()
        val vm = HomeViewModel(
            MutableStateFlow(emptyList()), { emptyList() }, { null }, { NOW }, { _, _ -> }, {}, setDefaultCity = { saved += it },
        )
        vm.pickCity(hyd)
        assertEquals(listOf(hyd), saved)
    }

    @Test fun heroLineUsesTheShortVenueLabel() {
        val v = alertView(1, AlertStatus.MATCH_FOUND, matchAt = NOW - 120_000)
        val long = v.copy(state = v.state!!.copy(watchedShows = v.state!!.watchedShows.map { it.copy(show = it.show.copy(venueName = "ALLU Cinemas: Kokapet")) }))
        assertEquals("Thu 1 Jan · 6:00 PM · ALLU Kokapet · 2D", long.heroLine())
    }

    @Test fun heroLineShowsTheSameFormatAsTheTicket() {
        val v = alertView(1, AlertStatus.MATCH_FOUND, matchAt = NOW - 120_000)
        fun line(attributes: String, edition: String) = v.copy(state = v.state!!.copy(watchedShows = v.state!!.watchedShows.map { it.copy(show = it.show.copy(attributes = attributes, edition = edition)) })).heroLine()
        assertEquals("BookMyShow's attributes first, as the ticket reads them", "Thu 1 Jan · 6:00 PM · ALLU Kokapet · Dolby Cinema", line("DOLBY CINEMA", "2D"))
        assertEquals("else the edition", "Thu 1 Jan · 6:00 PM · ALLU Kokapet · 2D", line("", "2D"))
        assertEquals("else nothing", "Thu 1 Jan · 6:00 PM · ALLU Kokapet", line("", ""))
    }

    @Test fun heroLineUsesTheMatchedShow() {
        val v = alertView(1, AlertStatus.MATCH_FOUND, matchAt = NOW - 120_000)
        assertEquals("Thu 1 Jan · 6:00 PM · ALLU Kokapet · 2D", v.heroLine())
        assertEquals(listOf("G10", "G11"), v.heroSeats())
        assertEquals("MATCH FOUND · 2m ago", v.heroPill(NOW))
    }

    private fun withPicks(count: Int, picks: Set<String>) = alertView(1).let {
        it.copy(spec = it.spec.copy(seats = it.spec.seats.copy(count = count, pickedSeatIds = picks)))
    }

    @Test fun heroExactPicksListed() {
        // Every marked seat is needed: list them, in reading order (G2 before G10), none dropped.
        assertEquals(listOf("A2", "G2", "G9", "G10"), withPicks(4, setOf("G10", "G2", "A2", "G9")).heroSeats())
        assertEquals(listOf("G10"), withPicks(1, setOf("G10")).heroSeats())
        assertEquals(listOf("G1", "G2", "G3", "G4", "G5", "G6"), withPicks(6, (1..6).map { "G$it" }.toSet()).heroSeats())
    }

    @Test fun heroAreaShowsAnyNofM() {
        // 14 marked seats, any 2 of them: one crumb, the Review wording, not G1 and G10-G14.
        assertEquals(listOf("any 2 of 14 marked"), withPicks(2, (1..14).map { "G$it" }.toSet()).heroSeats())
        assertEquals(listOf("any 3 of 7 marked"), withPicks(3, (1..7).map { "H$it" }.toSet()).heroSeats())
    }

    @Test fun matchedSeatsReadInReadingOrder() {
        val v = alertView(1, AlertStatus.MATCH_FOUND, matchAt = NOW - 1_000)
        val shown = v.copy(state = v.state!!.copy(watchedShows = v.state!!.watchedShows.map { it.copy(matchedSeatIds = listOf("G10", "G9", "G2")) }))
        assertEquals(listOf("G2", "G9", "G10"), shown.heroSeats())
        assertEquals("Seats G2, G9, G10 open", shown.detail())
    }

    @Test fun heroLineFallsBackToTheStatusDetail() {
        assertEquals(alertView(1).detail(), alertView(1).heroLine())
        assertTrue(alertView(1).heroSeats().isEmpty())
    }

    @Test fun riskLabelsAreShortAndOrderedByImportance() {
        val battery = SetupItemFixture.battery(ok = false)
        val notif = app.seatcue.ui.setup.SetupItem("notifications", "Notifications allowed", false, null)
        assertEquals(listOf("Battery restricted"), riskLabels(listOf(battery)))
        assertEquals(listOf("Battery restricted", "Notifications off"), riskLabels(listOf(notif, battery)))
        assertTrue(riskLabels(listOf(SetupItemFixture.battery(ok = true))).isEmpty())
    }

    @Test fun subtitleSaysHowManyAreWatchingWhenSomeEndedOrPaused() {
        val list = listOf(alertView(1), alertView(2, AlertStatus.ENDED), alertView(3, AlertStatus.ENDED), alertView(4, AlertStatus.PAUSED))
        assertEquals("4 alerts · 1 watching · 1 paused · 2 ended", buildHomeState(list, false, NOW).subtitle)
        assertEquals("4 alerts · 1 watching · 1 paused · 2 ended · 1 issue", buildHomeState(list, true, NOW).subtitle)
        assertEquals("2 alerts · 1 watching · 1 ended", buildHomeState(listOf(alertView(1), alertView(2, AlertStatus.ENDED)), false, NOW).subtitle)
        // failing and stopped alerts are not "watching"; the parts add up to the alert count
        assertEquals("2 alerts · 1 ended · 1 stopped", buildHomeState(listOf(alertView(1, AlertStatus.STOPPED), alertView(2, AlertStatus.ENDED)), false, NOW).subtitle)
        assertEquals("3 alerts · 1 watching · 1 ended · 1 failing", buildHomeState(listOf(alertView(1), alertView(2, AlertStatus.FAILING), alertView(3, AlertStatus.ENDED)), false, NOW).subtitle)
        assertEquals("2 alerts · all healthy", buildHomeState(listOf(alertView(1), alertView(2)), false, NOW).subtitle)
    }

    @Test fun subtitleCountsSetupIssues() {
        assertEquals("1 alert · 1 issue", buildHomeState(listOf(alertView(1)), true, NOW, listOf("Battery restricted")).subtitle)
        assertEquals("1 alert · 2 issues", buildHomeState(listOf(alertView(1)), true, NOW, listOf("Battery restricted", "Notifications off")).subtitle)
        assertEquals("2 alerts · 1 failing · 1 issue", buildHomeState(listOf(alertView(1), alertView(2, AlertStatus.FAILING)), true, NOW, listOf("Battery restricted")).subtitle)
        assertEquals("1 alert · all healthy", buildHomeState(listOf(alertView(1)), false, NOW).subtitle)
    }

    // ---- now-showing collage loading ----

    private val blr = app.seatcue.core.bms.City("Bengaluru", "bengaluru", "BANG")
    private fun movie(code: String) = app.seatcue.core.bms.Movie(code, null, code, null)

    private fun vm(alerts: List<app.seatcue.data.AlertView>, fetch: suspend (app.seatcue.core.bms.City) -> List<app.seatcue.core.bms.Movie>): HomeViewModel {
        val vm = HomeViewModel(
            MutableStateFlow(alerts), { emptyList() }, { null }, { NOW }, { _, _ -> }, {}, fetchNowShowing = fetch,
        )
        // The state flow only runs (and records the alerts) while collected.
        kotlinx.coroutines.CoroutineScope(Dispatchers.Main).launch { vm.state.collect { } }
        return vm
    }

    @Test fun nowShowingLoadsOncePerCity() {
        val calls = mutableListOf<String>()
        val vm = vm(emptyList()) { calls += it.slug; listOf(movie(it.slug)) }
        vm.loadNowShowing(hyd); vm.loadNowShowing(hyd)
        assertEquals(listOf("hyderabad"), calls)
        vm.loadNowShowing(blr)
        assertEquals(listOf("hyderabad", "bengaluru"), calls)
        assertEquals(listOf("bengaluru"), vm.nowShowing.value.map { it.eventCode })
    }

    @Test fun collageFillsInPostersTheListingLackedAndSurvivesAFailedLookup() {
        val vm = HomeViewModel(
            MutableStateFlow(emptyList()), { emptyList() }, { null }, { NOW }, { _, _ -> }, {},
            fetchNowShowing = { listOf(movie("a"), movie("b"), movie("c"), movie("d")) },
            fetchPoster = { _, m -> if (m.eventCode == "b") throw java.io.IOException("offline") else "https://img/${m.eventCode}.jpg" },
        )
        kotlinx.coroutines.CoroutineScope(Dispatchers.Main).launch { vm.state.collect { } }
        vm.loadNowShowing(hyd)
        val byCode = vm.nowShowing.value.associate { it.eventCode to it.posterUrl }
        assertEquals("https://img/a.jpg", byCode["a"])
        assertEquals(null, byCode["b"])
        assertEquals("https://img/c.jpg", byCode["c"])
        assertEquals("only the three collage tiles are looked up", null, byCode["d"])
    }

    @Test fun nowShowingNotLoadedWhenAlertsExist() {
        var calls = 0
        val vm = vm(listOf(alertView(1))) { calls++; listOf(movie("a")) }
        vm.loadNowShowing(hyd)
        assertEquals(0, calls)
        assertTrue(vm.nowShowing.value.isEmpty())
    }

    @Test fun nowShowingRetriesAfterFailure() {
        var calls = 0
        val vm = vm(emptyList()) { calls++; if (calls == 1) throw java.io.IOException("offline") else listOf(movie("a")) }
        vm.loadNowShowing(hyd)
        assertTrue(vm.nowShowing.value.isEmpty())
        vm.loadNowShowing(hyd)
        assertEquals(2, calls)
        assertEquals(listOf("a"), vm.nowShowing.value.map { it.eventCode })
    }

    @Test fun staleNowShowingResponseIsIgnored() {
        val slow = kotlinx.coroutines.CompletableDeferred<List<app.seatcue.core.bms.Movie>>()
        val vm = vm(emptyList()) { if (it == hyd) slow.await() else listOf(movie("blr")) }
        vm.loadNowShowing(hyd)          // still waiting
        vm.loadNowShowing(blr)          // the user changed city
        assertEquals(listOf("blr"), vm.nowShowing.value.map { it.eventCode })
        slow.complete(listOf(movie("hyd")))
        assertEquals(listOf("blr"), vm.nowShowing.value.map { it.eventCode })
    }

    private fun posterVm(movies: List<app.seatcue.core.bms.Movie>, fetchPoster: suspend (app.seatcue.core.bms.City, app.seatcue.core.bms.Movie) -> String?): HomeViewModel {
        val vm = HomeViewModel(
            MutableStateFlow(emptyList()), { emptyList() }, { null }, { NOW }, { _, _ -> }, {},
            fetchNowShowing = { movies }, fetchPoster = fetchPoster,
        )
        kotlinx.coroutines.CoroutineScope(Dispatchers.Main).launch { vm.state.collect { } }
        return vm
    }

    @Test fun collageLooksUpOnlyAsManyMoviesAsItTakesToReachThreePostersOneAfterAnother() {
        val withPoster = app.seatcue.core.bms.Movie("a", null, "a", "https://img/a.jpg")
        val asked = mutableListOf<String>()
        val gate = kotlinx.coroutines.CompletableDeferred<Unit>()
        val vm = posterVm(listOf(movie("x"), withPoster, movie("b"), movie("c"), movie("d"))) { _, m ->
            asked += m.eventCode
            if (m.eventCode == "x") gate.await()
            "https://img/${m.eventCode}.jpg"
        }
        vm.loadNowShowing(hyd)
        assertEquals("one lookup at a time", listOf("x"), asked)
        gate.complete(Unit)
        assertEquals("one poster is known, so two lookups reach three", listOf("x", "b"), asked)
    }

    @Test fun collageDoesNoLookupsWhenThreeMoviesAlreadyHavePosters() {
        val asked = mutableListOf<String>()
        val has = { c: String -> app.seatcue.core.bms.Movie(c, null, c, "https://img/$c.jpg") }
        val vm = posterVm(listOf(movie("x"), has("a"), has("b"), has("c"))) { _, m -> asked += m.eventCode; null }
        vm.loadNowShowing(hyd)
        assertEquals(emptyList<String>(), asked)
    }

    @Test fun collageLookupsStopForACityTheUserLeftWhileOneWasInFlight() {
        val asked = mutableListOf<String>()
        val gate = kotlinx.coroutines.CompletableDeferred<Unit>()
        val vm = HomeViewModel(
            MutableStateFlow(emptyList()), { emptyList() }, { null }, { NOW }, { _, _ -> }, {},
            fetchNowShowing = { city -> if (city == hyd) listOf(movie("h1"), movie("h2"), movie("h3")) else listOf(app.seatcue.core.bms.Movie("b1", null, "b1", "https://img/b1.jpg")) },
            // The first lookup finishes even though its job was cancelled, so only the guard stands between it and the next lookup.
            fetchPoster = { _, m -> asked += m.eventCode; if (m.eventCode == "h1") withContext(NonCancellable) { gate.await() }; "https://img/${m.eventCode}.jpg" },
        )
        kotlinx.coroutines.CoroutineScope(Dispatchers.Main).launch { vm.state.collect { } }
        vm.loadNowShowing(hyd)
        assertEquals(listOf("h1"), asked)
        vm.loadNowShowing(blr)          // the user changed city while h1 was being looked up
        gate.complete(Unit)
        assertEquals("no lookup for the city that was left", listOf("h1"), asked)
        assertEquals(listOf("b1"), vm.nowShowing.value.map { it.eventCode })
    }
}
