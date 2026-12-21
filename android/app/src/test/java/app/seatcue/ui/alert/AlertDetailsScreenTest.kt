package app.seatcue.ui.alert

import app.seatcue.ui.kit.assertTouchTargetAtLeast
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import app.seatcue.core.bms.PosterArt
import app.seatcue.core.model.AlertSpec
import app.seatcue.core.model.AlertStatus
import app.seatcue.core.model.Show
import app.seatcue.core.watch.AlertWatchState
import app.seatcue.core.watch.SubWatchState
import app.seatcue.core.watch.WatchedShowState
import app.seatcue.data.AlertView
import app.seatcue.data.Appearance
import app.seatcue.data.Intervals
import app.seatcue.data.Motion
import app.seatcue.testutil.ImagesNeverLoadRule
import app.seatcue.testutil.NoAnimationsRule
import app.seatcue.testutil.SeatCueTestRunner
import app.seatcue.ui.components.ticketSpec
import app.seatcue.ui.theme.SeatCueTheme
import java.time.LocalDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

private const val NOW = 1_797_575_400_000L   // 18 Dec 2026, noon in the theatre's zone; the clock: 40 s after the check below

@RunWith(SeatCueTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AlertDetailsScreenTest {
    private val compose = createComposeRule()
    @get:Rule val rules: RuleChain = RuleChain.outerRule(NoAnimationsRule()).around(ImagesNeverLoadRule()).around(compose)

    private val names = mapOf("V1" to "ALLU Cinemas: Kokapet", "V2" to "PVR Nexus Mall")
    private fun showAt(h: Int, m: Int, day: Int, session: String = "S$h$m") =
        Show("V1", "ALLU Cinemas: Kokapet", "202612$day", session, "ET1", "Film", "2D", "Hindi", "DOLBY CINEMA", "Screen 1", LocalDateTime.of(2026, 12, day, h, m))

    private fun alert(
        status: AlertStatus = AlertStatus.WATCHING_SEATS, spec: AlertSpec = ticketSpec(), paused: Boolean = false, endedAt: Long? = null,
        watched: List<Show> = emptyList(), lastCheckedAt: Long? = NOW - 40_000, lastOkAt: Long? = NOW - 12 * 60_000L, nextDueAtMs: Long = 0, stage1Failing: Boolean = false,
        stage2BatchAt: Long? = NOW - 40_000,
    ): AlertView {
        val sub = SubWatchState(if (stage1Failing) "S1:V1:20261219" else "S2:V1:S1", consecutiveFailures = 3, lastOkAt = lastOkAt)
        return AlertView(
            7, spec, paused, endedAt,
            AlertWatchState(7, subWatches = mapOf(sub.key to sub), watchedShows = watched.map { WatchedShowState(it) }, status = status, lastCheckedAt = lastCheckedAt,
                nextDueAtMs = nextDueAtMs, stage2BatchAt = stage2BatchAt),
        )
    }

    private val events = mutableListOf<String>()
    private fun show(
        a: AlertView?, art: PosterArt? = null, issues: List<String> = emptyList(), intervals: Intervals = Intervals(60_000, 300_000), loading: Boolean = false,
    ) = compose.setContent {
        SeatCueTheme(Appearance(animations = Motion.REDUCED)) {
            AlertDetailsContent(
                AlertDetailsState(a, loading, names, issues, intervals), art, NOW,
                onBack = { events += "back" }, onSetPaused = { id, p -> events += "pause $id $p" }, onDelete = { events += "delete $it" },
                onWatchAgain = { events += "again $it" }, onFix = { events += "fix" },
            )
        }
    }

    private fun has(tag: String) = compose.onAllNodesWithTag(tag, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    private fun count(tag: String) = compose.onAllNodesWithTag(tag, useUnmergedTree = true).fetchSemanticsNodes().size
    private fun text(tag: String) = compose.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode().config
        .getOrNull(SemanticsProperties.Text)?.joinToString("") { it.text }
    private fun description(tag: String) = compose.onNodeWithTag(tag).fetchSemanticsNode().config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString()

    private val three = listOf(showAt(19, 30, 19), showAt(22, 45, 19), showAt(16, 15, 20))

    @Test fun statusPillPerState() {
        show(alert(watched = three))
        assertEquals("WATCHING · 3 SHOWS", text("pill-text")); assertEquals("Watching, 3 shows", description("status-pill"))
    }

    @Test fun statusPillWaiting() { show(alert(AlertStatus.WAITING_FOR_SHOWS)); assertEquals("WAITING FOR SHOWS", text("pill-text")); assertEquals("Waiting for shows", description("status-pill")) }
    @Test fun statusPillFailing() { show(alert(AlertStatus.FAILING, stage1Failing = true)); assertEquals("FAILING", text("pill-text")); assertEquals("Failing", description("status-pill")) }
    @Test fun statusPillPaused() { show(alert(paused = true, watched = three)); assertEquals("PAUSED", text("pill-text")); assertEquals("Paused", description("status-pill")) }
    @Test fun statusPillEnded() {
        show(alert(endedAt = NOW - 1)); assertEquals("ENDED · ALL DATES PASSED", text("pill-text")); assertEquals("Ended, all dates passed", description("status-pill"))
    }
    @Test fun statusPillOneShow() { show(alert(watched = listOf(three[0]))); assertEquals("WATCHING · 1 SHOW", text("pill-text")) }

    @Test fun heroIsTheMatchHero() {
        show(alert(watched = three), art = PosterArt("http://x/l.jpg", "http://x/p.jpg"))
        assertEquals("Film", text("hero-title")); assertTrue(has("art-landscape")); assertTrue(has("poster"))
    }

    @Test fun backLinkGoesBack() { show(alert()); compose.onNodeWithTag("back").performClick(); assertEquals(listOf("back"), events) }

    @Test fun summaryTicketReplacesTheReviewSentence() {
        show(alert())
        assertTrue(has("alert-ticket")); assertEquals("Sat 19–Sun 20", text("ticket-dates")); assertEquals("2 together", text("ticket-seats"))
        assertEquals("ALLU Kokapet", text("ticket-venue")); assertEquals("+ PVR Nexus Mall", text("ticket-more"))
    }

    @Test fun fixedShowUsesShowTicket() {
        val fixed = showAt(19, 30, 19)
        show(alert(spec = ticketSpec(dates = listOf("20261219")).copy(fixedShow = fixed), watched = listOf(fixed)))
        assertTrue("the show's own ticket", has("ticket")); assertTrue(!has("alert-ticket")); assertEquals("7:30 PM", text("ticket-time"))
        assertEquals(1, count("ticket")); assertTrue("no list repeating the one show", !has("watching-list"))
    }

    @Test fun everyShowTicketStubIsThirtyPercentOfItsTicket() {
        show(alert(watched = three))
        assertEquals(3, count("ticket"))
        (0 until 3).forEach { i ->
            compose.onAllNodesWithTag("ticket", useUnmergedTree = true)[i].performScrollTo()
            val ticket = compose.onAllNodesWithTag("ticket", useUnmergedTree = true)[i].fetchSemanticsNode().boundsInRoot.width
            val stub = compose.onAllNodes(hasTestTag("ticket-stub") and hasAnyAncestor(hasTestTag("ticket")), useUnmergedTree = true)[i].fetchSemanticsNode().boundsInRoot.width
            assertEquals("ticket $i", 0.30f, stub / ticket, 0.01f)
        }
    }

    @Test fun watchingListsCompactTickets() {
        show(alert(watched = three))
        assertEquals("WATCHING SEATS IN", text("watching-heading"))
        assertTrue(has("watching-list"))
        // One summary ticket plus one compact ticket per watched show: those have no format badge, no "in N" tag.
        assertEquals(3, count("ticket")); assertEquals("only the summary has a format badge", 1, count("ticket-format")); assertEquals(0, count("ticket-tag"))
        assertEquals(listOf("Screen 1 · checked 40 s ago"), compose.onAllNodesWithTag("ticket-screen", useUnmergedTree = true).fetchSemanticsNodes()
            .map { it.config.getOrNull(SemanticsProperties.Text)!!.joinToString("") { t -> t.text } }.distinct())
        assertEquals(listOf("7:30 PM", "10:45 PM", "4:15 PM"), compose.onAllNodesWithTag("ticket-time", useUnmergedTree = true).fetchSemanticsNodes()
            .map { it.config.getOrNull(SemanticsProperties.Text)!!.joinToString("") { t -> t.text } })
    }

    @Test fun watchingShowsStatusCardRows() {
        show(alert(watched = three, nextDueAtMs = NOW + 2 * 60_000L + 5_000))
        assertTrue(has("status-card"))
        assertEquals("ALLU Kokapet + PVR Nexus Mall · 2 dates", text("row-Checking-detail"))
        assertEquals("Every 60 s", text("row-Every")); assertEquals("Next check in 3 min", text("row-Every-detail"))
        assertEquals("Shows watched", text("row-Shows watched")); assertEquals("3 shows", text("row-Shows watched-detail"))
        assertEquals("Last check", text("row-Last check")); assertEquals("40 s ago", text("row-Last check-detail"))
        assertTrue(has("watching-list"))
    }

    @Test fun watchingStatusCardHasNoNextCheckWhenUnknown() {
        show(alert(watched = listOf(three[0])))
        assertEquals("Every 60 s", text("row-Every")); assertTrue(!has("row-Every-detail")); assertEquals("1 show", text("row-Shows watched-detail"))
    }

    @Test fun watchingStatusCardUsesTheSeatInterval() { show(alert(watched = three), intervals = Intervals(30_000, 300_000)); assertEquals("Every 30 s", text("row-Every")) }

    @Test fun fixedShowStatusCardCarriesLastCheck() {
        val fixed = showAt(19, 30, 19)
        show(alert(spec = ticketSpec(dates = listOf("20261219")).copy(fixedShow = fixed), watched = listOf(fixed)))
        assertEquals("40 s ago", text("row-Last check-detail")); assertEquals("1 show", text("row-Shows watched-detail"))
    }

    @Test fun waitingShowsCheckRows() {
        show(alert(AlertStatus.WAITING_FOR_SHOWS, lastCheckedAt = NOW - 2 * 60_000L, nextDueAtMs = NOW + 2 * 60_000L + 5_000))
        assertTrue(has("status-card"))
        assertEquals("Checking", text("row-Checking")); assertEquals("ALLU Kokapet + PVR Nexus Mall · 2 dates", text("row-Checking-detail"))
        assertEquals("Every 5 min", text("row-Every")); assertEquals("Next check in 3 min", text("row-Every-detail"))
        assertEquals("Last check 2 min ago", text("row-Last check")); assertEquals("No shows yet", text("row-Last check-detail"))
        listOf("row-Checking-icon", "row-Every-icon", "row-Last check-icon").forEach { assertTrue(it, has(it)) }
        assertTrue(!has("watching-list"))
    }

    @Test fun waitingBeforeTheFirstCheck() {
        show(alert(AlertStatus.WAITING_FOR_SHOWS, lastCheckedAt = null, nextDueAtMs = 0))
        assertEquals("Every 5 min", text("row-Every")); assertTrue("no next-check time yet", !has("row-Every-detail"))
        assertEquals("Last check", text("row-Last check")); assertEquals("Not checked yet", text("row-Last check-detail"))
    }

    @Test fun failingShowsAmberCardAndFix() {
        show(alert(AlertStatus.FAILING, stage1Failing = true, watched = emptyList()))
        assertEquals("Can't reach BookMyShow. Last good check 12 min ago. SeatCue keeps retrying.", text("failing-card"))
        assertEquals("every 5 min", text("row-Retrying-value")); assertTrue(!has("fix"))
    }

    @Test fun failingBecauseOfAPhoneSettingOffersFix() {
        show(alert(AlertStatus.FAILING, stage1Failing = true), issues = listOf("Battery restricted"))
        assertEquals("Can't reach BookMyShow. Last good check 12 min ago. SeatCue keeps retrying. Phone settings that may be in the way: Battery restricted.", text("failing-card"))
        compose.onNodeWithTag("fix").performScrollTo().performClick(); assertEquals(listOf("fix"), events)
    }

    @Test fun stoppedAlertHasNoFixButton() {
        show(alert(AlertStatus.STOPPED, stage1Failing = true), issues = listOf("Battery restricted"))
        assertTrue(has("failing-card")); assertTrue("Setup can't fix a refused request", !has("fix"))
    }

    @Test fun waitingPillUsesTheGradientsLastStop() {
        var t: app.seatcue.ui.theme.SeatCueTokens? = null
        compose.setContent { SeatCueTheme(Appearance(animations = Motion.REDUCED)) { t = app.seatcue.ui.theme.LocalSeatCueTokens.current } }
        val tk = t!!
        val lilac = tk.primaryStops.last()   // the only stop on a single-colour theme
        val (bg, fg) = pillColours(tk, DetailsKind.WAITING)
        assertEquals(lilac.copy(alpha = 0.14f).compositeOver(tk.bg), bg)
        assertEquals(app.seatcue.ui.theme.Contrast.ensure(lilac, bg), fg)
    }

    @Test fun watchingListLeavesOutShowsThatHaveStarted() {
        show(alert(watched = listOf(showAt(11, 0, 18), showAt(19, 30, 18), showAt(16, 15, 19))))   // it is noon on the 18th
        assertEquals(listOf("7:30 PM", "4:15 PM"), compose.onAllNodesWithTag("ticket-time", useUnmergedTree = true).fetchSemanticsNodes()
            .map { it.config.getOrNull(SemanticsProperties.Text)!!.joinToString("") { t -> t.text } })
    }

    @Test fun failingSeatWatchRetriesAtTheSeatInterval() {
        show(alert(AlertStatus.FAILING, watched = three)); assertEquals("every 1 min", text("row-Retrying-value"))
    }

    @Test fun failingWithNoGoodCheckSaysSo() {
        show(alert(AlertStatus.FAILING, stage1Failing = true, lastOkAt = null))
        assertEquals("Can't reach BookMyShow. No good check yet. SeatCue keeps retrying.", text("failing-card"))
    }

    @Test fun pauseResumeToggles() {
        show(alert(watched = three))
        assertTrue(has("pause-icon")); assertEquals("Pause", text("pause-label")); compose.onNodeWithTag("pause").performClick(); assertEquals(listOf("pause 7 true"), events)
    }

    @Test fun resumeWhenPaused() {
        show(alert(paused = true, watched = three))
        assertTrue("Resume lives in the banner", !has("pause")); assertTrue(!has("status-card"))
        assertEquals("Paused — not checking", text("paused-banner-title")); assertTrue(has("paused-banner-icon"))
        compose.onNodeWithTag("banner-resume").performScrollTo().performClick(); assertEquals(listOf("pause 7 false"), events)
        assertTrue("Delete stays at the bottom", has("delete"))
    }

    @Test fun activeAlertHasNoPausedBanner() { show(alert(watched = three)); assertTrue(!has("paused-banner")) }

    @Test fun bottomButtonsCarryIcons() {
        show(alert(endedAt = NOW - 1)); assertTrue(has("watch-again-icon")); assertTrue(has("delete-icon"))
    }

    @Test fun deleteReturnsHomeWithUndo() {
        show(alert(watched = three))
        compose.onNodeWithTag("delete").performClick()
        // The screen only reports it: Home (where the user lands) runs the delete and shows its existing undo.
        assertEquals(listOf("delete 7"), events)
    }

    @Test fun endedOffersWatchAgainInsteadOfPause() {
        show(alert(endedAt = NOW - 1, watched = emptyList()))
        assertTrue(!has("pause")); assertEquals("Watch again", text("watch-again-label"))
        assertEquals("Ended · the dates passed", text("state-line"))
        assertEquals("Checked", text("row-Checked")); assertEquals("0 shows were ever listed", text("row-Checked-detail"))
        compose.onNodeWithTag("watch-again").performClick(); assertEquals(listOf("again 7"), events)
    }

    @Test fun endedFixedShowSaysTheDatePassed() {
        val fixed = showAt(19, 30, 19)
        show(alert(endedAt = NOW - 1, spec = ticketSpec(dates = listOf("20261219")).copy(fixedShow = fixed)))
        assertEquals("Ended · the show's date passed", text("state-line"))
        assertEquals("Last check", text("row-Last check")); assertEquals("18 Dec 2026", text("row-Last check-detail"))
    }

    @Test fun endedLineCountsTheWatchedShows() {
        show(alert(endedAt = NOW - 1, watched = three)); assertEquals("Watched 3 shows · no seats opened", text("state-line"))
        assertEquals("3 shows were ever listed", text("row-Checked-detail"))
    }

    @Test fun ticketsReadAsOneDescription() {
        show(alert(watched = three))
        assertEquals("Saturday 19 December to Sunday 20 December, Evening, ALLU Kokapet and PVR Nexus Mall, Dolby Cinema, 2 together", description("alert-ticket"))
        val d = compose.onAllNodesWithTag("ticket").fetchSemanticsNodes().map { it.config.getOrNull(SemanticsProperties.ContentDescription)!!.joinToString() }
        assertEquals("7:30 PM, Saturday 19 December, ALLU Kokapet, Screen 1, checked 40 s ago", d[0])
        assertEquals(3, d.size)
    }

    @Test fun missingAlertGoesBack() { show(null); compose.waitForIdle(); assertEquals(listOf("back"), events) }
    @Test fun loadingShowsNoActionsAndDoesNotLeave() { show(null, loading = true); compose.waitForIdle(); assertTrue(events.isEmpty()); assertTrue(!has("delete")) }

    @Test fun theFixLinkHasA48dpTouchTarget() {
        show(alert(AlertStatus.FAILING, stage1Failing = true), issues = listOf("Battery restricted"))
        compose.onNodeWithTag("fix").performScrollTo().assertTouchTargetAtLeast(label = "Fix")
    }
}
