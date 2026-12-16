package app.seatcue.ui.home

import android.app.Application
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.test.core.app.ApplicationProvider
import app.seatcue.TestApp
import app.seatcue.appGraph
import app.seatcue.quietSpec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Delete-with-undo against the real repository: the watch must not see the alert during the undo window. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = TestApp::class)
class HomeDeleteTest {
    private val graph = ApplicationProvider.getApplicationContext<Application>().appGraph
    private val repo = graph.repository

    @Before fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())
    @After fun tearDown() = Dispatchers.resetMain()

    private fun vm() = HomeViewModel(
        repo.observeAlerts(), { emptyList() }, { null }, { NOW },
        pauseAlert = { id, p -> repo.setPaused(id, p) }, deleteAlert = { repo.delete(id = it) }, appScope = graph.appScope,
    )

    private suspend fun active() = repo.activeAlerts().map { it.id }
    private suspend fun all() = repo.observeAlerts().first().map { it.id }

    @Test fun deleteIsPausedDuringUndoWindow() = runTest(UnconfinedTestDispatcher()) {
        val id = repo.create(quietSpec())
        val vm = vm()
        backgroundScope.launch { vm.state.collect {} }
        vm.delete(id)
        assertTrue(active().isEmpty())                         // out of the watch at once
        assertEquals(listOf(id), all())                        // but still in the database
        advanceTimeBy(HomeViewModel.UNDO_MS + 1)
        assertTrue(all().isEmpty())
    }

    @Test fun undoRestoresPreviousPausedState() = runTest(UnconfinedTestDispatcher()) {
        val running = repo.create(quietSpec())
        val paused = repo.create(quietSpec()).also { repo.setPaused(it, true) }
        val vm = vm()
        backgroundScope.launch { vm.state.collect {} }
        vm.delete(running); vm.delete(paused)
        vm.undoDelete(running); vm.undoDelete(paused)
        advanceTimeBy(HomeViewModel.UNDO_MS * 2)
        assertEquals(listOf(running), active())                // the paused one stays paused
        assertEquals(setOf(running, paused), all().toSet())
        assertEquals(2, vm.state.value.total)
    }

    @Test fun viewModelClearedCommitsDelete() = runTest(UnconfinedTestDispatcher()) {
        val id = repo.create(quietSpec())
        val store = ViewModelStore()
        val vm = ViewModelProvider(store, object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST") override fun <T : ViewModel> create(modelClass: Class<T>): T = vm() as T
        })[HomeViewModel::class.java]
        backgroundScope.launch { vm.state.collect {} }
        vm.delete(id)
        store.clear()
        assertTrue(all().isEmpty())
    }
}
