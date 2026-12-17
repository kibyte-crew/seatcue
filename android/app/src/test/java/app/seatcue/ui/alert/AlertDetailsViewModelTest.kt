package app.seatcue.ui.alert

import app.seatcue.core.bms.PosterArt
import app.seatcue.core.model.AlertSpec
import app.seatcue.core.model.AlertStatus
import app.seatcue.data.AlertView
import app.seatcue.data.Intervals
import app.seatcue.ui.home.alertView
import app.seatcue.ui.setup.SetupItem
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class AlertDetailsViewModelTest {
    @Before fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())
    @After fun tearDown() = Dispatchers.resetMain()

    private val alerts = MutableStateFlow<List<AlertView>?>(null)
    private val paused = mutableListOf<Pair<Long, Boolean>>()
    private var art: PosterArt? = PosterArt("http://x/l.jpg", "http://x/p.jpg")
    private var artFails = false
    private var names: Map<String, String> = mapOf("V1" to "ALLU Cinemas: Kokapet")
    private var namesFail = false
    private var setupReads = 0
    private var items = listOf(SetupItem("battery", "Battery usage unrestricted", ok = true, fixIntent = null))

    private fun vm(id: Long = 1) = AlertDetailsViewModel(
        id, alertFlow = kotlinx.coroutines.flow.flow { alerts.collect { if (it != null) emit(it) } },
        posterFor = { if (artFails) throw java.io.IOException("offline"); art },
        theatreNames = { _: AlertSpec -> if (namesFail) throw java.io.IOException("offline"); names },
        setupItems = { setupReads++; items }, intervals = { Intervals(seatMs = 60_000, stage1Ms = 300_000) },
        pauseAlert = { i, p -> paused += i to p },
    )

    @Test fun loadsTheAlertThenItsPosterAndNames() = runTest {
        val vm = vm()
        assertTrue(vm.state.value.loading)
        alerts.value = listOf(alertView(1, title = "Monsoon Static"))
        val s = vm.state.value
        assertFalse(s.loading); assertEquals("Monsoon Static", s.alert?.spec?.movieTitle)
        assertEquals(mapOf("V1" to "ALLU Cinemas: Kokapet"), s.theatreNames)
        assertEquals(art, vm.poster.value)
        assertEquals(Intervals(60_000, 300_000), s.intervals)
    }

    @Test fun deletedAlertEndsLoadingWithNoAlert() = runTest {
        val vm = vm(id = 9)
        alerts.value = listOf(alertView(1))
        assertTrue("another alert's id leaves it unresolved", vm.state.value.alert == null)
    }

    @Test fun failedLookupsStillShowTheAlert() = runTest {
        artFails = true; namesFail = true
        val vm = vm()
        alerts.value = listOf(alertView(1))
        assertEquals(1L, vm.state.value.alert?.id); assertNull(vm.poster.value); assertTrue(vm.state.value.theatreNames.isEmpty())
    }

    @Test fun namesAreLearnedFromStoredShowsWhenTheLookupFails() = runTest {
        namesFail = true
        val vm = vm()
        alerts.value = listOf(alertView(1, nextShow = java.time.LocalDateTime.of(2099, 1, 1, 18, 0)))
        // The fixture's watched show is at venue V1 "ALLU Kokapet".
        assertEquals("ALLU Kokapet", vm.state.value.theatreNames["V1"])
    }

    @Test fun fixShowsOnlyWhenAPhoneSettingIsOff() = runTest {
        val vm = vm()
        alerts.value = listOf(alertView(1, status = AlertStatus.FAILING))
        assertTrue(vm.state.value.settingIssues.isEmpty())
        items = listOf(SetupItem("battery", "Battery usage unrestricted", ok = false, fixIntent = null), SetupItem("city", "Default city chosen", ok = false, fixIntent = null))
        vm.refreshSetup()
        assertEquals(listOf("Battery restricted"), vm.state.value.settingIssues)
    }

    @Test fun entryDoesNotReadTheSetupChecklistItself() = runTest {
        val vm = vm()
        alerts.value = listOf(alertView(1))
        assertEquals("the screen's resume does the first read", 0, setupReads)
        vm.refreshSetup()
        assertEquals(1, setupReads)
    }

    @Test fun setPausedGoesThrough() = runTest {
        val vm = vm()
        alerts.value = listOf(alertView(1))
        vm.setPaused(true); vm.setPaused(false)
        assertEquals(listOf(1L to true, 1L to false), paused)
    }

}
