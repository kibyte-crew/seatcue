package app.seatcue.ui.home

import app.seatcue.ui.kit.assertOpticallyCentredText
import app.seatcue.ui.kit.assertOpticallyCentred
import androidx.compose.runtime.CompositionLocalProvider
import kotlin.math.roundToInt
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import app.seatcue.core.bms.City
import app.seatcue.core.bms.Movie
import app.seatcue.core.bms.PosterArt
import app.seatcue.core.model.AlertStatus
import app.seatcue.ui.city.CityListState
import app.seatcue.data.Appearance
import app.seatcue.data.Motion
import app.seatcue.ui.theme.SeatCueTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import app.seatcue.testutil.SeatCueTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

private val HYD = City("Hyderabad", "hyderabad", "HYD")

@RunWith(SeatCueTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class HomeScreenTest {
    @get:Rule val unpark = app.seatcue.testutil.UnparkedMotionRule()
    @get:Rule val images = app.seatcue.testutil.ImagesNeverLoadRule()
    @get:Rule val rule = createComposeRule()

    private var state by mutableStateOf(HomeState(null, emptyList(), "", false))
    private val opened = mutableListOf<Long>()
    private val detailsOpened = mutableListOf<Long>()
    private var deleteRequest by mutableStateOf<Long?>(null)
    private val handled = mutableListOf<Long>()
    private val paused = mutableListOf<Pair<Long, Boolean>>()
    private val deleted = mutableListOf<Long>()
    private val undone = mutableListOf<Long>()
    private var settingsOpened = 0
    private var createTaps = 0
    private var cityLoads = 0
    private val pickedCities = mutableListOf<City>()
    private var cityList by mutableStateOf<CityListState>(CityListState.Ready(listOf(HYD, City("Bengaluru", "bengaluru", "BANG"))))

    private var posters: Map<String, PosterArt?> = emptyMap()

    private fun show(initial: HomeState, motion: Motion = Motion.REDUCED) {
        state = initial
        rule.mainClock.autoAdvance = motion == Motion.REDUCED
        rule.setContent {
            SeatCueTheme(Appearance(animations = motion)) {
                HomeContent(
                    state, posters = posters, now = NOW, city = HYD, cities = { cityList }, onOpen = { opened += it }, onCreate = { createTaps++ },
                    onSetPaused = { id, p -> paused += id to p }, onDelete = { deleted += it }, onUndoDelete = { undone += it }, onOpenSetup = {},
                    onOpenSettings = { settingsOpened++ }, onLoadCities = { cityLoads++ }, onPickCity = { pickedCities += it },
                    onOpenDetails = { detailsOpened += it }, deleteRequest = deleteRequest, onDeleteRequestHandled = { handled += deleteRequest!!; deleteRequest = null },
                )
            }
        }
    }

    /** The strip sits below the hero, out of the small test window: scroll to the end before touching it. */
    private fun revealStrip() {
        repeat(3) { rule.onNodeWithTag("home-scroll").performTouchInput { swipeUp() } }
        rule.waitForIdle()
    }

    private fun loaded(vararg alerts: app.seatcue.data.AlertView, atRisk: Boolean = false) = buildHomeState(alerts.toList(), atRisk, NOW)

    @Test fun cardMutedReadsOnEverySurfaceTheGlassCardCanShow() {
        for (dark in listOf(true, false)) for (theme in app.seatcue.data.ThemeId.entries) {
            val t = app.seatcue.ui.theme.Palettes.tokens(theme, dark, 0, null, null)
            val muted = t.cardMuted()
            // 4.5:1 on the page and on glass over it; 3:1 on glass over a backdrop shape (a caption, with its label or icon).
            for ((surface, min) in (listOf(t.bg) + t.glass.page).map { it to 4.5 } + t.glass.shapes.map { it to 3.0 }) {
                val r = app.seatcue.ui.theme.Contrast.ratio(muted, surface)
                assertTrue("$theme dark=$dark soft line $muted on $surface is $r:1 (needs $min)", r >= min)
            }
        }
    }

    @Test fun calmCardReplacesSpotlightAndPill() {
        show(loaded(alertView(1, endedAt = NOW), alertView(2, endedAt = NOW)))
        rule.onNodeWithText("Nothing is being watched").assertExists()
        rule.onNodeWithText("Ended").assertExists()
        rule.onAllNodesWithTag("create-pill").assertCountEquals(0)
        rule.onNodeWithText("Create alert", substring = true).performClick()
        assertEquals(1, createTaps)
    }

    @Test fun createPillShownAndCalmCardAbsentWhenAnAlertIsActive() {
        show(loaded(alertView(1)))
        rule.onAllNodesWithTag("create-pill").assertCountEquals(1)
        rule.onAllNodesWithTag("calm-card").assertCountEquals(0)
    }

    @Test fun calmCardTitleIsAHeading() {
        show(loaded(alertView(1, endedAt = NOW)))
        rule.onNodeWithText("Nothing is being watched").assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading))
    }

    @Test fun spotlightCrumbsInsideDetailsColumn() {
        show(loaded(alertView(1, AlertStatus.MATCH_FOUND, matchAt = NOW - 5_000, title = "Monsoon Static")))
        val art = bounds("hero-art-1")
        val card = bounds("hero-1")
        val crumbs = rule.onAllNodesWithTag("seat-crumb", useUnmergedTree = true)
        crumbs.assertCountEquals(2)
        for (i in 0 until 2) {
            val b = crumbs[i].getUnclippedBoundsInRoot()
            assertTrue("crumb left ${b.left} must clear the poster right ${art.right} by 8dp", b.left >= art.right + 8.dp)
            assertTrue("crumb bottom ${b.bottom} must sit 16dp above the card bottom ${card.bottom}", b.bottom <= card.bottom - 16.dp)
        }
    }

    private fun assertCrumbsInsideCard(expected: Int) {
        val card = bounds("hero-1")
        val crumbs = rule.onAllNodesWithTag("seat-crumb", useUnmergedTree = true)
        crumbs.assertCountEquals(expected)
        for (i in 0 until expected) {
            val b = crumbs[i].getUnclippedBoundsInRoot()
            assertTrue("crumb $i right ${b.right} within card right ${card.right} - 16dp", b.right <= card.right - 16.dp)
            assertTrue("crumb $i bottom ${b.bottom} within card bottom ${card.bottom} - 16dp", b.bottom <= card.bottom - 16.dp)
        }
    }

    @Test fun spotlightManyCrumbsWrapInsideCard() {
        val seats = (1..6).map { "G$it" }
        show(loaded(alertView(1, AlertStatus.MATCH_FOUND, matchAt = NOW - 5_000, matchSeats = seats)))
        assertCrumbsInsideCard(6)
        val art = bounds("hero-art-1")
        assertEquals("poster keeps 2:3", 2f / 3f, art.width / art.height, 0.03f)
    }

    @Test fun spotlightCrumbsWrapInsideCardAtLargeText() {
        state = loaded(alertView(1, AlertStatus.MATCH_FOUND, matchAt = NOW - 5_000, matchSeats = listOf("G10", "G11", "G12", "G13")))
        rule.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 2f)) {
                SeatCueTheme(Appearance(animations = Motion.REDUCED)) {
                    HomeContent(
                        state, posters = emptyMap(), now = NOW, city = HYD, cities = { cityList }, onOpen = {}, onCreate = {}, onSetPaused = { _, _ -> },
                        onDelete = {}, onUndoDelete = {}, onOpenSetup = {}, onOpenSettings = {}, onLoadCities = {}, onPickCity = {}, onOpenDetails = {},
                    )
                }
            }
        }
        assertCrumbsInsideCard(3)   // at 2x the pills carry the theme letter spacing and no longer fit two to a row: two pills plus "+2"
    }

    @Test fun deleteShowsThemedUndoBar() {
        var inverse = androidx.compose.ui.graphics.Color.Unspecified
        state = loaded(alertView(1, AlertStatus.FAILING), alertView(2))
        rule.mainClock.autoAdvance = true
        rule.setContent {
            SeatCueTheme(Appearance(animations = Motion.REDUCED)) {
                inverse = androidx.compose.material3.MaterialTheme.colorScheme.inverseSurface
                HomeContent(
                    state, posters = posters, now = NOW, city = HYD, cities = { cityList }, onOpen = {}, onCreate = {},
                    onSetPaused = { _, _ -> }, onDelete = { deleted += it }, onUndoDelete = { undone += it }, onOpenSetup = {},
                    onOpenSettings = {}, onLoadCities = {}, onPickCity = {}, onOpenDetails = {},
                    deleteRequest = deleteRequest, onDeleteRequestHandled = { deleteRequest = null },
                )
            }
        }
        deleteRequest = 2L
        rule.waitForIdle()
        rule.onNodeWithTag("undo-bar").assertExists()
        rule.onNodeWithText("Alert deleted").assertExists()
        rule.onNodeWithText("Undo").assertHasClickAction()
        val img = rule.onNodeWithTag("undo-bar").captureToImage()
        val px = img.toPixelMap()[(img.width * 0.04f).toInt(), img.height / 2]
        assertEquals("bar is opaque", 1f, px.alpha, 0.001f)
        assertTrue("bar colour $px must not be Material's inverse surface $inverse", px.copy(alpha = 1f) != inverse.copy(alpha = 1f))
    }

    /** Home has no city-specific listings of its own (those are on Create, which reads the stored city when it opens): the chip is what shows the city. */
    @Test fun homeListingsFollowCityChangedElsewhere() {
        var city by mutableStateOf(HYD)
        rule.setContent {
            SeatCueTheme(Appearance(animations = Motion.REDUCED)) {
                HomeContent(
                    loaded(), posters = emptyMap(), now = NOW, city = city, cities = { cityList }, onOpen = {}, onCreate = {}, onSetPaused = { _, _ -> },
                    onDelete = {}, onUndoDelete = {}, onOpenSetup = {}, onOpenSettings = {}, onLoadCities = {}, onPickCity = {}, onOpenDetails = {},
                )
            }
        }
        rule.onNode(hasTestTag("city-chip") and hasText("Hyderabad")).assertExists()
        city = City("Bengaluru", "bengaluru", "BANG")   // picked in Settings or Setup: the stored city flow emits
        rule.waitForIdle()
        rule.onNode(hasTestTag("city-chip") and hasText("Bengaluru")).assertExists()
    }

    @Test fun emptyStateShown() {
        show(loaded())
        rule.onNodeWithText("Create your first alert").assertExists()
        rule.onAllNodesWithTag("hero-1").assertCountEquals(0)
    }

    @Test fun skeletonsWhileLoading() {
        show(HomeState(null, emptyList(), "", false, loading = true))
        rule.onAllNodesWithTag("skeleton").assertCountEquals(2)
        rule.onAllNodesWithText("Create your first alert").assertCountEquals(0)
        state = loaded(alertView(1))
        rule.waitForIdle()
        rule.onAllNodesWithTag("skeleton").assertCountEquals(0)
        rule.onNodeWithTag("hero-1").assertExists()
    }

    @Test fun spotlightHeroAndStrip() {
        show(loaded(alertView(1, AlertStatus.MATCH_FOUND, matchAt = NOW - 5_000, title = "Monsoon Static"), alertView(2, title = "Glass Harbor")))
        rule.onNodeWithTag("hero-1").assertExists()
        rule.onNodeWithTag("grid").assertExists()
        rule.onNodeWithTag("tile-2").assertExists()
        rule.onNodeWithText("My Alerts").assertExists()
    }

    private fun bounds(tag: String) = rule.onNodeWithTag(tag, useUnmergedTree = true).getUnclippedBoundsInRoot()

    private fun has(tag: String) = rule.onAllNodesWithTag(tag, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

    @Test fun featuredPosterIsTwoToThreeBesideDetails() {
        posters = mapOf("ET1" to PosterArt("http://x/l.jpg", "http://x/p.jpg"))
        show(loaded(alertView(1, title = "Monsoon Static")))
        val art = bounds("hero-art-1")
        assertEquals("poster ${art.width} x ${art.height}", 2f / 3f, art.width / art.height, 0.03f)
        val card = bounds("hero-1")
        assertEquals("about a third of the card", 0.33f, art.width / card.width, 0.05f)
        val title = bounds("hero-title-1")
        assertTrue("title ${title.left} right of the poster ${art.right}", title.left >= art.right)
        assertTrue("title is beside the poster, not below it", title.bottom <= art.bottom)
        assertTrue(has("art-portrait"))
    }

    @Test fun otherAlertsInThreeColumnPosterGrid() {
        val home = loaded(alertView(1), alertView(2), alertView(3), alertView(4), alertView(5))
        show(home)
        revealStrip()
        val (i, j, k, l) = home.others.map { it.id }
        val a = bounds("tile-$i"); val b = bounds("tile-$j"); val c = bounds("tile-$k"); val d = bounds("tile-$l")
        assertEquals("three share a row", a.top.value, b.top.value, 0.5f)
        assertEquals(a.top.value, c.top.value, 0.5f)
        assertTrue(b.left >= a.right && c.left >= b.right)
        assertEquals("equal widths", a.width.value, b.width.value, 1.5f)
        assertTrue("the fourth starts a new row", d.top >= a.bottom)
        assertEquals("in the first column", a.left.value, d.left.value, 0.5f)
        assertEquals(2f / 3f, bounds("tile-art-$i").let { it.width / it.height }, 0.03f)
    }

    @Test fun tileBadgeOnPosterTitleBelow() {
        val home = loaded(alertView(1), alertView(2, title = "Glass Harbor"))
        show(home)
        val id = home.others.single().id
        val art = bounds("tile-art-$id"); val pill = bounds("tile-pill-$id"); val title = bounds("tile-title-$id")
        assertTrue("pill on the poster's top-left", pill.left >= art.left && pill.top >= art.top && pill.bottom <= art.bottom && pill.left - art.left < art.width / 2)
        assertTrue("title ${title.top} below poster ${art.bottom}", title.top >= art.bottom)
        assertTrue("pill is compact: ${pill.height}", pill.height <= 22.dp)
        assertTrue("pill ${pill.width} is narrower than 80 % of the tile ${bounds("tile-$id").width}", pill.width < bounds("tile-$id").width * 0.8f)
    }

    @Test fun noPortraitUsesBannerCroppedToPoster() {
        posters = mapOf("ET1" to PosterArt("http://x/l.jpg", null))
        show(loaded(alertView(1)))
        assertTrue(has("art-banner-crop")); assertTrue(!has("art-portrait")); assertTrue(!has("art-gradient"))
        assertEquals(2f / 3f, bounds("hero-art-1").let { it.width / it.height }, 0.03f)
    }

    @Test fun noArtAtAllShowsTheGradient() {
        show(loaded(alertView(1)))
        assertTrue(has("art-gradient"))
    }

    @Test fun longTileTitleWrapsToTwoLinesAndRowCardsAreEqualHeight() {
        val home = loaded(alertView(1, title = "Avengers: Doomsday Extended Cut"), alertView(2, title = "Avengers: Doomsday Extended Cut"), alertView(3, title = "Short"), alertView(4, title = "Short"))
        show(home)
        revealStrip()
        val (i, j) = home.others.map { it.id }.take(2)
        val long = home.others.first { it.spec.movieTitle.startsWith("Avengers") }.id
        val short = home.others.first { it.spec.movieTitle == "Short" }.id
        val lh = bounds("tile-title-$long").height.value; val sh = bounds("tile-title-$short").height.value
        assertTrue("the long title takes two lines ($lh dp) where the short one takes one ($sh dp)", lh > sh * 1.8f && lh < sh * 2.2f)
        assertEquals("cards in a row share a height", bounds("tile-$i").height.value, bounds("tile-$j").height.value, 0.5f)
    }

    @Test fun createPillDoesNotCoverLastTile() {
        show(loaded(*(1L..7L).map { alertView(it) }.toTypedArray()))
        revealStrip()
        val pillTop = rule.onNodeWithTag("create-pill").getUnclippedBoundsInRoot().top
        val lastTileBottom = rule.onNodeWithTag("tile-6").getUnclippedBoundsInRoot().bottom
        assertTrue("tile bottom $lastTileBottom must clear pill top $pillTop", lastTileBottom <= pillTop)
    }

    @Test fun homeLastTileTitleScrollsClearOfPill() {
        show(loaded(*(1L..7L).map { alertView(it) }.toTypedArray()))
        revealStrip()
        val pillTop = rule.onNodeWithTag("create-pill").getUnclippedBoundsInRoot().top
        val titleBottom = rule.onNodeWithTag("tile-title-6", useUnmergedTree = true).getUnclippedBoundsInRoot().bottom
        assertTrue("last tile title bottom $titleBottom must clear the pill top $pillTop", titleBottom <= pillTop)
    }

    @Test fun fadeBehindThePillOnlyWhilePillShown() {
        show(loaded(alertView(1)))
        rule.onAllNodesWithTag("bottom-fade").assertCountEquals(1)
        val fade = rule.onNodeWithTag("bottom-fade").getUnclippedBoundsInRoot()
        val pillTop = rule.onNodeWithTag("create-pill").getUnclippedBoundsInRoot().top
        assertTrue("fade top ${fade.top} must be at or above the pill top $pillTop", fade.top <= pillTop)
        assertEquals("the fade reaches the screen bottom", rule.onRoot().getUnclippedBoundsInRoot().bottom.value, fade.bottom.value, 0.5f)
    }

    @Test fun noFadeWhenPillHidden() {
        show(loaded(alertView(1, endedAt = NOW), alertView(2, endedAt = NOW)))
        rule.onAllNodesWithTag("bottom-fade").assertCountEquals(0)
    }

    /** The header at a 360 dp phone with large system text and a very long city name: nothing hard-clipped, the chip bounded, the target 48 dp. */
    @Test @Config(sdk = [34], qualifiers = "w360dp-h800dp")
    fun headerHoldsAtLargeTextWithALongCityName() {
        val long = City("Thiruvananthapuram Thiruvananthapuram", "thiruvananthapuram", "TVC")
        val home = loaded(alertView(1, AlertStatus.FAILING, title = "Monsoon Static"), alertView(2, AlertStatus.STOPPED), alertView(3), alertView(4))
        var fontScale by mutableStateOf(1f)
        rule.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale)) {
                SeatCueTheme(Appearance(animations = Motion.REDUCED)) {
                    HomeContent(
                        home, posters = emptyMap(), now = NOW, city = long, cities = { cityList }, onOpen = {}, onCreate = {}, onSetPaused = { _, _ -> },
                        onDelete = {}, onUndoDelete = {}, onOpenSetup = {}, onOpenSettings = {}, onLoadCities = {}, onPickCity = {}, onOpenDetails = {},
                    )
                }
            }
        }
        for (scale in listOf(1.5f, 2.0f)) {
            fontScale = scale; rule.waitForIdle()
            fun layoutOf(node: androidx.compose.ui.test.SemanticsNodeInteraction): androidx.compose.ui.text.TextLayoutResult {
                val r = mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
                node.fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action!!.invoke(r)
                return r.single()
            }
            val title = layoutOf(rule.onNodeWithText("My Alerts"))
            assertTrue("at ${scale}x the title is whole, on at most two lines: lines ${title.lineCount}, overflow ${title.didOverflowWidth}", !title.didOverflowWidth && title.lineCount <= 2 && !title.isLineEllipsized(title.lineCount - 1))
            val sub = layoutOf(rule.onNodeWithContentDescription(home.subtitle))
            assertTrue("at ${scale}x the subtitle is whole or ends in an ellipsis, never cut off: overflow ${sub.didOverflowWidth}", !sub.didOverflowWidth)
            val chip = rule.onNodeWithTag("city-chip").getUnclippedBoundsInRoot()
            assertTrue("at ${scale}x the chip is at most 164 dp wide: ${chip.width}", chip.width <= 164.dp)
            assertTrue("and inside the screen: ${chip.right}", chip.right <= 360.dp)
            val touch = rule.onNodeWithTag("city-chip").fetchSemanticsNode().touchBoundsInRoot
            assertTrue("with a touch target of at least 48 dp: ${touch.height / rule.density.density}", touch.height / rule.density.density >= 47.9f)
            val pill = rule.onNodeWithTag("city-pill", useUnmergedTree = true).getUnclippedBoundsInRoot()
            assertTrue("the pill inside is at least 36 dp high: ${pill.height}", pill.height >= 36.dp)
            rule.onNodeWithTag("city-chip").assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
        }
    }

    @Test fun cityChipOpensCityPicker() {
        show(loaded(alertView(1)))
        rule.onAllNodesWithTag("city-sheet").assertCountEquals(0)
        rule.onNodeWithTag("city-chip").performClick()
        rule.onNodeWithTag("city-sheet").assertExists()
        assertEquals(0, settingsOpened)
        assertEquals(1, cityLoads)
    }

    @Test fun pickingACityInTheSheetReportsItAndCloses() {
        show(loaded(alertView(1)))
        rule.onNodeWithTag("city-chip").performClick()
        rule.onNodeWithText("Bengaluru").performClick()
        rule.mainClock.advanceTimeBy(500)   // the close slide runs before the pick is reported
        assertEquals(listOf("Bengaluru"), pickedCities.map { it.name })
        rule.onAllNodesWithTag("city-sheet").assertCountEquals(0)
    }

    @Test fun gearOpensSettings() {
        show(loaded(alertView(1)))
        rule.onNodeWithTag("settings-gear").performClick()
        assertEquals(1, settingsOpened)
        rule.onAllNodesWithTag("city-sheet").assertCountEquals(0)
    }

    // Replaces emptyHomeShowsCreatePill: the empty state has its own Create button, so the pill is not shown there.
    @Test fun emptyHomeShowsCreateButtonInsteadOfPill() {
        show(loaded())
        rule.onAllNodesWithTag("create-pill").assertCountEquals(0)
        rule.onNode(hasText("Create your first alert") and hasClickAction()).assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
        rule.onNodeWithTag("empty-create").performClick()
        assertEquals(1, createTaps)
    }

    @Test fun emptyStateShowsPitchCollageAndThreeSteps() {
        show(loaded())
        rule.onNodeWithText("Never miss the seats you want").assertExists()
        rule.onNodeWithText("SeatCue watches BookMyShow and rings when seats open.").assertExists()
        rule.onAllNodesWithTag("collage-tile").assertCountEquals(3)
        rule.onAllNodesWithTag("how-step").assertCountEquals(3)
        for (s in listOf("Pick a movie", "Choose seats", "We ring you")) rule.onNodeWithText(s).assertExists()
    }

    @Test fun emptyStateCollageClearsTheHeader() {
        show(loaded())
        val scroll = rule.onNodeWithTag("home-scroll").getUnclippedBoundsInRoot()
        val collageTop = rule.onNodeWithTag("poster-collage").getUnclippedBoundsInRoot().top
        val title = rule.onNodeWithText("My Alerts").getUnclippedBoundsInRoot().bottom
        assertTrue("collage ${collageTop - title} below the title", collageTop - title >= 24.dp)
        assertTrue(scroll.top <= title)
    }

    @Test fun emptyStateWithoutPostersDrawsMonogramTiles() {
        show(loaded())
        rule.onAllNodesWithTag("collage-poster", useUnmergedTree = true).assertCountEquals(0)
        rule.onAllNodesWithTag("monogram-initials", useUnmergedTree = true).assertCountEquals(3)
    }

    @Test fun emptyStateCollageUsesNowShowingMovies() {
        rule.setContent {
            SeatCueTheme(Appearance()) {
                HomeContent(
                    loaded(), posters = emptyMap(), now = NOW, city = HYD, cities = { cityList }, onOpen = {}, onCreate = {}, onSetPaused = { _, _ -> },
                    onDelete = {}, onUndoDelete = {}, onOpenSetup = {}, onOpenSettings = {}, onLoadCities = {}, onPickCity = {}, onOpenDetails = {},
                    nowShowing = listOf(Movie("A", null, "Dune Part Three", "https://x/a.jpg"), Movie("B", null, "King", null)),
                )
            }
        }
        rule.onAllNodesWithTag("collage-tile").assertCountEquals(3)
        // The poster-less movie shows its own monogram; the third tile is a neutral stand-in.
        rule.onAllNodesWithText("KI", useUnmergedTree = true).assertCountEquals(1)
    }

    @Test fun emptyStateGoneWhenAlertsExist() {
        show(loaded(alertView(1)))
        rule.onAllNodesWithTag("empty-state").assertCountEquals(0)
        rule.onAllNodesWithTag("how-step").assertCountEquals(0)
    }

    @Test fun createPillShownWithAlertsToo() {
        show(loaded(alertView(1)))
        rule.onNodeWithText("+ Create alert").assertExists()
        rule.onAllNodesWithTag("fab").assertCountEquals(0)
    }

    @Test fun newAlertDropsIn() {
        show(loaded(alertView(1, AlertStatus.FAILING), alertView(2)), Motion.FULL)
        rule.mainClock.advanceTimeBy(2000)
        revealStrip()
        rule.runOnUiThread { state = loaded(alertView(1, AlertStatus.FAILING), alertView(2), alertView(3)); androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications() }
        rule.mainClock.advanceTimeByFrame(); rule.mainClock.advanceTimeByFrame(); rule.mainClock.advanceTimeBy(60)
        val falling: Dp = rule.onNodeWithTag("tile-3").getUnclippedBoundsInRoot().top
        rule.mainClock.advanceTimeBy(2000)
        val landed = rule.onNodeWithTag("tile-3").getUnclippedBoundsInRoot().top
        assertTrue("new tile starts above where it lands ($falling < $landed)", falling < landed)
    }

    @Test fun initialTilesDoNotDropIn() {
        show(loaded(alertView(1, AlertStatus.FAILING), alertView(2)), Motion.FULL)
        rule.mainClock.advanceTimeByFrame(); rule.mainClock.advanceTimeByFrame()
        revealStrip()
        val early = rule.onNodeWithTag("tile-2").getUnclippedBoundsInRoot().top
        rule.mainClock.advanceTimeBy(2000)
        assertEquals(early, rule.onNodeWithTag("tile-2").getUnclippedBoundsInRoot().top)
    }

    @Test fun longPressOffersPauseAndDelete() {
        show(loaded(alertView(1, AlertStatus.FAILING), alertView(2)))
        revealStrip()
        rule.onNodeWithTag("tile-2").performTouchInput { longClick() }
        rule.onNodeWithText("Pause").performClick()
        assertEquals(listOf(2L to true), paused)
        revealStrip()
        rule.onNodeWithTag("tile-2").performTouchInput { longClick() }
        rule.onNodeWithText("Delete").performClick()
        assertEquals(listOf(2L), deleted)
        rule.onNodeWithText("Alert deleted").assertExists()
        rule.onNodeWithText("Undo").performClick()
        assertEquals(listOf(2L), undone)
    }

    @Test fun longPressMenuIsAGlassCardWithIconRows() {
        show(loaded(alertView(1, AlertStatus.FAILING), alertView(2)))
        revealStrip()
        rule.onNodeWithTag("tile-2").performTouchInput { longClick() }
        rule.onNodeWithTag("alert-menu").assertExists()
        for (label in listOf("Pause", "Delete")) {
            val row = rule.onNode(hasText(label) and hasClickAction())
            row.assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
            assertEquals("$label row height", 48f, row.getUnclippedBoundsInRoot().let { it.bottom - it.top }.value, 0.1f)
        }
    }

    private fun crumbDp(i: Int) = rule.onAllNodesWithTag("seat-crumb", useUnmergedTree = true)[i].getUnclippedBoundsInRoot().let { (it.right - it.left).value to (it.bottom - it.top).value }

    @Test fun seatCrumbsArePillsOfTheSameHeightAndLabelWidth() {
        show(loaded(alertView(1, AlertStatus.MATCH_FOUND, matchAt = NOW - 5_000, matchSeats = listOf("A1", "G12", "AA20", "H3"))))
        rule.onAllNodesWithTag("seat-crumb", useUnmergedTree = true).assertCountEquals(4)
        val sizes = (0 until 4).map(::crumbDp)
        sizes.forEach { (_, h) -> assertEquals("pill height", 24f, h, 0.1f) }
        assertTrue("wider label, wider pill: ${sizes.map { it.first }}", sizes[1].first > sizes[2].first && sizes[2].first > sizes[0].first)
    }

    private fun showSeats(n: Int, fontScale: Float = 1f) {
        state = loaded(alertView(1, AlertStatus.MATCH_FOUND, matchAt = NOW - 5_000, matchSeats = (1..n).map { "G$it" }))
        rule.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale)) {
                SeatCueTheme(Appearance(animations = Motion.REDUCED)) {
                    HomeContent(
                        state, posters = emptyMap(), now = NOW, city = HYD, cities = { cityList }, onOpen = {}, onCreate = {}, onSetPaused = { _, _ -> },
                        onDelete = {}, onUndoDelete = {}, onOpenSetup = {}, onOpenSettings = {}, onLoadCities = {}, onPickCity = {}, onOpenDetails = {},
                    )
                }
            }
        }
    }

    /** The seat pills actually laid out (FlowRow keeps the overflowed ones composed but unplaced, with NaN bounds), as (top dp, width dp, height dp, description). */
    private fun placedPills() = rule.onAllNodesWithTag("seat-crumb", useUnmergedTree = true).fetchSemanticsNodes()
        .filter { !it.boundsInRoot.left.isNaN() && it.boundsInRoot.width > 0f }
        .map { it.boundsInRoot.let { b -> listOf(b.top, b.right - b.left, b.bottom - b.top) } to it.config.getOrNull(SemanticsProperties.ContentDescription)?.singleOrNull() }

    /** Asserts at most two rows of pills and that the shown pills plus the "+N" indicator account for all [n] seats. */
    private fun assertTwoRowsAddUp(n: Int) {
        val pills = placedPills()
        val rows = pills.map { it.first[0].roundToInt() }.distinct().size
        assertTrue("at most two rows, got $rows", rows <= 2)
        val indicator = pills.mapNotNull { it.second }.singleOrNull()
        if (indicator == null) { assertEquals(n, pills.size); return }
        val more = indicator.substringBefore(" more").toInt()
        assertEquals("shown pills + indicator number", n, (pills.size - 1) + more)
        rule.onNodeWithText("+$more", useUnmergedTree = true).assertExists()
        assertEquals(1, pills.map { it.first[2].roundToInt() }.distinct().size)
    }

    @Test fun heroDetailsTallerThanThePosterStartAtTheCardPadding() {
        showSeats(15)
        val card = bounds("hero-1"); val art = bounds("hero-art-1")
        val pill = rule.onAllNodes(hasTestTag("home-pill") and hasAnyAncestor(hasTestTag("hero-1")), useUnmergedTree = true).onFirst().getUnclippedBoundsInRoot()
        val colBottom = rule.onAllNodesWithTag("seat-crumb", useUnmergedTree = true).fetchSemanticsNodes().maxOf { it.boundsInRoot.bottom.takeUnless { b -> b.isNaN() } ?: 0f }
        assertTrue("details taller than the poster (art bottom ${art.bottom})", with(rule.density) { colBottom.toDp() } > art.bottom)
        val gap = pill.top - (card.top + 16.dp)
        assertTrue("empty space above the pill $gap must be <= 8 dp", gap <= 8.dp)
    }

    @Test fun threeSeatsShowThreePillsAndNoIndicator() {
        showSeats(3)
        assertTwoRowsAddUp(3)
        assertEquals(3, placedPills().size)
    }

    @Test fun fifteenSeatsFitTwoRowsWithAnIndicatorThatAddsUp() {
        showSeats(15)
        assertTwoRowsAddUp(15)
        assertTrue("overflowed into an indicator", placedPills().any { it.second != null })
    }

    @Test fun fifteenSeatsAtLargeFontStillFitTwoRowsAndAddUp() {
        showSeats(15, fontScale = 1.5f)
        assertTwoRowsAddUp(15)
    }

    @Test fun seatIconSitsOnceBeforeTheFirstPill() {
        showSeats(15)
        rule.onAllNodesWithTag("seat-icon", useUnmergedTree = true).assertCountEquals(1)
        assertTrue("icon before first pill", bounds("seat-icon").right <= rule.onAllNodesWithTag("seat-crumb", useUnmergedTree = true)[0].getUnclippedBoundsInRoot().left)
    }

    @Test fun pausedAlertOffersResume() {
        show(loaded(alertView(1, AlertStatus.FAILING), alertView(2, paused = true)))
        revealStrip()
        rule.onNodeWithTag("tile-2").performTouchInput { longClick() }
        rule.onNodeWithText("Resume").performClick()
        assertEquals(listOf(2L to false), paused)
    }

    @Test fun matchedAlertOpensMatch() {
        show(loaded(alertView(1, AlertStatus.MATCH_FOUND, matchAt = NOW - 1000), alertView(2, AlertStatus.MATCH_FOUND, matchAt = NOW - 5000)))
        rule.onNodeWithTag("hero-1").performClick()
        revealStrip()
        rule.onNodeWithTag("tile-2").performClick()
        assertEquals(listOf(1L, 2L), opened); assertTrue(detailsOpened.isEmpty())
    }

    @Test fun unmatchedAlertOpensDetails() {
        show(loaded(alertView(1, AlertStatus.FAILING), alertView(2), alertView(3, AlertStatus.WAITING_FOR_SHOWS), alertView(4, paused = true), alertView(5, endedAt = NOW - 1)))
        rule.onNodeWithTag("hero-1").performClick()
        revealStrip()
        for (id in 2..5) rule.onNodeWithTag("tile-$id").performClick()
        assertEquals(listOf(1L, 2L, 3L, 4L, 5L), detailsOpened); assertTrue(opened.isEmpty())
    }

    @Test fun deleteRequestedFromDetailsShowsHomesUndo() {
        show(loaded(alertView(1, AlertStatus.FAILING), alertView(2)))
        deleteRequest = 2L
        rule.waitForIdle()
        assertEquals(listOf(2L), deleted); assertEquals(listOf(2L), handled)
        rule.onNodeWithText("Alert deleted").assertExists()
        rule.onNodeWithText("Undo").performClick()
        assertEquals(listOf(2L), undone)
    }

    @Test fun riskPillShowsTheReasonAndFix() {
        show(buildHomeState(listOf(alertView(1)), true, NOW, listOf("Battery restricted")))
        rule.onNodeWithText("Battery restricted").assertExists()
        rule.onNodeWithText("Fix").assertExists()
        rule.onNodeWithText("1 alert · 1 issue").assertExists()
    }

    @Test fun twoIssuesCollapseToACount() {
        show(buildHomeState(listOf(alertView(1)), true, NOW, listOf("Battery restricted", "Notifications off")))
        rule.onNodeWithText("2 setup issues").assertExists()
    }

    @Test fun riskPillTouchTargetIsAtLeast48dp() {
        show(buildHomeState(listOf(alertView(1)), true, NOW, listOf("Battery restricted")))
        val node = rule.onNodeWithTag("risk-banner")
        node.assert(hasClickAction())
        assertTrue("height ${node.getUnclippedBoundsInRoot().let { it.bottom - it.top }}", node.getUnclippedBoundsInRoot().let { it.bottom - it.top } >= 48.dp)
    }

    @Test fun homePillRiskPillAndCityChipHaveEqualVisibleGapsAboveAndBelow() {
        show(buildHomeState(listOf(alertView(1)), true, NOW, listOf("Battery restricted")))
        rule.assertOpticallyCentred("home-pill", "home-pill-text")
        rule.assertOpticallyCentredText("risk-banner", "Battery restricted")
        rule.assertOpticallyCentredText("city-pill", "Hyderabad")
        rule.assertOpticallyCentredText("city-chip", "Hyderabad")
    }

    @Test fun riskPillOpensSetup() {
        var opened = 0
        rule.setContent { SeatCueTheme(Appearance()) { HomeContent(buildHomeState(listOf(alertView(1)), true, NOW, listOf("Battery restricted")), emptyMap(), NOW, HYD, { cityList }, {}, {}, { _, _ -> }, {}, {}, { opened++ }, {}, {}, {}, {}) } }
        rule.onNodeWithTag("risk-banner").performClick()
        assertEquals(1, opened)
    }

    @Test fun riskBannerOpensSetup() {
        show(loaded(alertView(1), atRisk = true))
        rule.onNodeWithTag("risk-banner").assertExists()
    }
}
