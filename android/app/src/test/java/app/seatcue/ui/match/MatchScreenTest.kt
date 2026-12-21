package app.seatcue.ui.match

import app.seatcue.ui.kit.assertTouchTargetAtLeast
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertHasNoClickAction
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.click
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onAllNodesWithTag
import app.seatcue.core.bms.PosterArt
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import app.seatcue.core.model.Seat
import app.seatcue.core.model.SeatLayout
import app.seatcue.core.model.SeatRow
import app.seatcue.core.model.Show
import app.seatcue.data.Appearance
import app.seatcue.ui.components.ticketFormat
import app.seatcue.data.Motion
import app.seatcue.testutil.NoAnimationsRule
import app.seatcue.ui.theme.SeatCueTheme
import java.time.LocalDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import app.seatcue.testutil.SeatCueTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(SeatCueTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MatchScreenTest {
    private val compose = createComposeRule()
    @get:Rule val rules: RuleChain = RuleChain.outerRule(NoAnimationsRule()).around(app.seatcue.testutil.ImagesNeverLoadRule()).around(compose)

    private val show = Show("V1", "ALLU Kokapet", "20991231", "S1", "ET1", "Film", "2D", "Hindi", "", "Screen 1", LocalDateTime.of(2099, 12, 31, 18, 0))
    private val layout = SeatLayout(
        mapOf("A" to "Gold"),
        listOf(SeatRow("G", "G", "A", (12 downTo 1).mapIndexed { i, n -> Seat("G", i + 1, n, "A", '1') })),
    )
    private val state = MatchState(
        show, layout, setOf("G10", "G11"), "x", title = "Film", seatIds = listOf("G10", "G11"), bookingUrl = "https://example.test/book",
        line = Freshness("Re-checked just now: G10, G11 still free · H12 was taken 30s ago"),
    )
    private val booked = mutableListOf<String>()
    private var kept = 0

    private var back = 0
    private var retried = 0
    private fun show(s: MatchState = state, now: Long = 0, art: PosterArt? = null) = compose.setContent {
        SeatCueTheme(Appearance(animations = Motion.REDUCED)) {
            MatchContent(7, s, art, now, onSelect = {}, onBook = { booked += it }, onKeepWatching = { kept++ }, onBack = { back++ }, onRetry = { retried++ })
        }
    }

    @Test fun matchMapFullyAboveButtonsAtEnd() {
        show()
        repeat(4) { compose.onNodeWithTag("match-scroll").performTouchInput { swipeUp() } }
        compose.waitForIdle()
        val mapBottom = compose.onNodeWithTag("seat-map").getUnclippedBoundsInRoot().bottom
        val buttonTop = compose.onNodeWithText("Keep watching other shows").getUnclippedBoundsInRoot().top
        assertTrue("map bottom $mapBottom must clear the first button top $buttonTop", mapBottom <= buttonTop)
        compose.onAllNodesWithTag("bottom-fade").assertCountEquals(1)
    }

    @Test fun bookOpensTheBookingLink() {
        show()
        compose.onNodeWithText("Book on BookMyShow").performClick()
        assertEquals(listOf("https://example.test/book"), booked)
    }

    private fun has(tag: String) = compose.onAllNodesWithTag(tag, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

    @Test fun heroUsesLandscape() {
        show(art = PosterArt("http://x/l.jpg", "http://x/p.jpg"))
        assertTrue("landscape", has("art-landscape")); assertTrue("no fit", !has("art-fit"))
    }

    @Test fun noLandscapeShowsFitOverBackdrop() {
        show(art = PosterArt(null, "http://x/p.jpg"))
        assertTrue(has("art-fit")); assertTrue(has("art-backdrop")); assertTrue(!has("art-landscape"))
    }

    @Test fun noPosterShowsGradientCard() {
        show(art = PosterArt(null, null))
        assertTrue(has("art-gradient")); assertTrue(!has("art-fit")); assertTrue(!has("art-landscape"))
    }

    @Test fun keepWatchingGoesBack() {
        show()
        compose.onNodeWithText("Keep watching other shows").performClick()
        assertEquals(1, kept)
    }

    @Test fun buttonsSitBelowThePoster() {
        show()
        val poster = compose.onNodeWithTag("poster").getUnclippedBoundsInRoot()
        for (text in listOf("Book on BookMyShow", "Keep watching other shows")) {
            val b = compose.onNodeWithText(text).getUnclippedBoundsInRoot()
            assertTrue("$text (${b.top}) must start below the poster bottom (${poster.bottom})", b.top >= poster.bottom)
        }
    }

    @Test fun showsSeatsAndFreshnessLine() {
        show()
        compose.onNodeWithContentDescription("G10 matched").assertExists()
        compose.onNodeWithTag("freshness").performScrollTo()
        compose.onNodeWithText("Re-checked just now: G10, G11 still free · H12 was taken 30s ago").assertExists()
    }

    @Test fun bookIsTheBigInkButtonBelowTheOutlinedKeepWatching() {
        show()
        compose.onNodeWithTag("keep-watching").assertExists().assertHasClickAction()
        compose.onNodeWithTag("book").assertExists()
        compose.onNodeWithTag("button-icon", useUnmergedTree = true).assertExists()
        compose.onNodeWithTag("cta-icon", useUnmergedTree = true).assertExists()
        val keep = compose.onNodeWithTag("keep-watching").getUnclippedBoundsInRoot()
        val book = compose.onNodeWithTag("book").getUnclippedBoundsInRoot()
        assertTrue("keep-watching (${keep.bottom}) sits above book (${book.top})", keep.bottom < book.top)
        assertTrue("gap ${book.top - keep.bottom}", (book.top - keep.bottom).value >= 8f)
        assertEquals(56f, (book.bottom - book.top).value, 0.5f)
        assertEquals(48f, (keep.bottom - keep.top).value, 0.5f)
        compose.onNodeWithTag("keep-watching").performClick(); assertEquals(1, kept)
        compose.onNodeWithTag("book").performClick(); assertEquals(1, booked.size)
    }

    @Test fun matchShowsBothActions() {
        show()
        compose.onNodeWithText("Book on BookMyShow").assertIsDisplayed()
        compose.onNodeWithText("Keep watching other shows").assertIsDisplayed()
    }

    @Test fun matchShowsTheMockTexts() {
        show()
        compose.onNodeWithText("‹ My Alerts").performClick()
        assertEquals(1, back)
        compose.onNodeWithTag("hero-title").assertTextEquals("Film")
        compose.onNodeWithTag("match-details").assertDoesNotExist()
    }

    @Test fun freshnessCardIsSpacedBelowTheTicket() {
        show()
        val ticket = compose.onNodeWithTag("ticket").getUnclippedBoundsInRoot()
        val fresh = compose.onNodeWithTag("freshness").getUnclippedBoundsInRoot()
        assertTrue("gap ${fresh.top - ticket.bottom} must be at least 12 dp", (fresh.top - ticket.bottom).value >= 11.5f)
    }

    @Test fun matchUsesTicket() {
        show()
        compose.onNodeWithTag("ticket").assertExists()
        compose.onNodeWithTag("ticket-time", useUnmergedTree = true).assertTextEquals("6:00 PM")
        compose.onNodeWithTag("ticket-date", useUnmergedTree = true).assertTextEquals("Thu 31 Dec")
        compose.onNodeWithTag("ticket-venue", useUnmergedTree = true).assertTextEquals("ALLU Kokapet")
        compose.onNodeWithTag("ticket-screen", useUnmergedTree = true).assertTextEquals("Screen 1")
        compose.onNodeWithTag("ticket-tag", useUnmergedTree = true).assertDoesNotExist()
    }

    @Test fun matchTicketStubIsAQuarterOfTheTicket() {
        show()
        val ticket = compose.onNodeWithTag("ticket").fetchSemanticsNode().boundsInRoot.width
        val stub = compose.onNodeWithTag("ticket-stub", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot.width
        assertEquals(0.30f, stub / ticket, 0.01f)
    }

    @Test fun matchAndAlarmUseSameFormat() {
        // No attributes: both fall back to the edition.
        show()
        compose.onNodeWithTag("ticket-format", useUnmergedTree = true).assertTextEquals("2D")
        assertEquals("2D", show.ticketFormat())
    }

    @Test fun matchTicketTagFollowsNow() {
        // 2099-12-31 18:00 IST is 12:30 UTC; an hour and a half before that.
        val now = java.time.LocalDateTime.of(2099, 12, 31, 16, 30).atZone(java.time.ZoneId.of("Asia/Kolkata")).toInstant().toEpochMilli()
        show(now = now)
        compose.onNodeWithTag("ticket-tag", useUnmergedTree = true).assertTextEquals("in 1 h")
    }

    @Test fun noOpenSeatsHasNoTicket() {
        show(state.copy(show = null))
        compose.onNodeWithTag("ticket").assertDoesNotExist()
        compose.onNodeWithText("No open seats to show").assertExists()
    }

    private val failed = state.copy(
        layout = null, line = Freshness("Couldn't re-check just now. Last seen free: G10, G11 at 4:39 PM", failed = true),
    )

    @Test fun matchRecheckFailureIsFriendly() {
        show(failed)
        compose.onNodeWithText("Couldn't re-check just now. Last seen free: G10, G11 at 4:39 PM").assertExists()
        compose.onAllNodesWithText("BookMyShow reported", substring = true).assertCountEquals(0)
        compose.onNodeWithTag("seat-chips").assertExists()
        compose.onNodeWithText("G10").assertExists(); compose.onNodeWithText("G11").assertExists()
    }

    @Test fun theRetryLinkHave48dpTouchTargets() {
        show(failed)
        compose.onNodeWithTag("retry").performScrollTo().assertTouchTargetAtLeast(label = "Retry")
    }

    @Test fun matchRetryRechecks() {
        show(failed)
        compose.onNodeWithText("Retry").performScrollTo().performClick()
        assertEquals(1, retried)
    }

    @Test fun retryShowsProgress() {
        show(failed.copy(line = failed.line.copy(retrying = true)))
        compose.onNodeWithText("Re-checking…").assertExists()
        compose.onNodeWithText("Retry").assertDoesNotExist()
    }

    @Test fun noRetryWhenTheCheckWorked() {
        show()
        compose.onNodeWithText("Retry").assertDoesNotExist()
    }

    @Test fun matchMapNotEditable() {
        show(state.copy(wanted = setOf("G5")))
        compose.onNodeWithContentDescription("G10 matched").assertExists().assertHasNoClickAction()
        compose.onNodeWithContentDescription("G5 free").assertExists().assertHasNoClickAction()
        compose.onNodeWithTag("seat-map").performTouchInput { click(center) }
        compose.onNodeWithContentDescription("G5 free").assertExists()
        compose.onNodeWithContentDescription("G5 wanted").assertDoesNotExist()
    }
}

class MatchAgoTickTest {
    @Test fun waitsForTheTextToChange() {
        assertEquals(5_000L, msUntilAgoChanges(0, 0))        // "just now" holds for 5 s
        assertEquals(1_000L, msUntilAgoChanges(0, 5_000))    // then the seconds roll each second
        assertEquals(400L, msUntilAgoChanges(0, 30_600))
        assertEquals(60_000L, msUntilAgoChanges(0, 60_000))  // minutes
        assertEquals(30_000L, msUntilAgoChanges(0, 90_000))
        assertEquals(3_600_000L - 7_200_000L % 3_600_000L, msUntilAgoChanges(0, 7_200_000))
    }
}
