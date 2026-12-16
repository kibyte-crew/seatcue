package app.seatcue.ui.home

import app.seatcue.core.model.AlertStatus
import java.time.LocalDateTime
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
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

    @Test fun postersLoadOncePerMovieAndFailureIsNull() = runTest(UnconfinedTestDispatcher()) {
        val calls = mutableListOf<String?>()
        val alerts = MutableStateFlow<List<app.seatcue.data.AlertView>>(listOf(alertView(1), alertView(2)))
        val vm = HomeViewModel(alerts, { emptyList() }, posterFor = { calls += it.eventCode; error("offline") }, now = { NOW }, pauseAlert = { _, _ -> }, deleteAlert = {})
        backgroundScope.launch { vm.state.collect {} }
        assertEquals(listOf("ET1"), calls)                       // both alerts are for ET1
        assertNull(vm.posters.value["ET1"])
    }
}
