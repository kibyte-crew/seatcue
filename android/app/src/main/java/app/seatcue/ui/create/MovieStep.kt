package app.seatcue.ui.create

import app.seatcue.ui.kit.opticalCentred
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.debounce
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.semantics.contentDescription
import app.seatcue.ui.components.cardSurface
import app.seatcue.ui.kit.InlineErrorRow
import app.seatcue.ui.kit.NotFoundState
import app.seatcue.ui.kit.icons.SymbolIcons
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.LinearGradientShader
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.seatcue.core.bms.Movie
import app.seatcue.ui.kit.HairlineCard
import app.seatcue.ui.kit.MockChip
import app.seatcue.ui.kit.SearchField
import app.seatcue.ui.kit.SectionLabel
import app.seatcue.ui.theme.Contrast
import app.seatcue.ui.theme.LocalSeatCueTokens
import coil3.compose.AsyncImage
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

private val SidePad = 21.dp
private const val TallRatio = 171f / 119f     // mock tile height / width
private const val ShortRatio = 107f / 119f

/** About 2.45 tiles fit the content width (two 12 dp gaps), as in the mock where the third tile peeks in. */
@Composable
private fun tileWidth(): Dp = ((LocalConfiguration.current.screenWidthDp.dp - SidePad * 2 - 24.dp) / 2.45f)
private val TileShape = RoundedCornerShape(18.dp)

/** Mock spec "Placeholder artwork": 165deg, 3 stops. A tile without a poster (or whose poster fails) gets one of these by event code. */
private val Placeholders = listOf(
    listOf(Color(0xFFC98B6B), Color(0xFF6E2A3A), Color(0xFF1A0C12)),
    listOf(Color(0xFF8FB5C9), Color(0xFF2F4A66), Color(0xFF0D1520)),
    listOf(Color(0xFFA9C4A0), Color(0xFF3A5A48), Color(0xFF0E1813)),
    listOf(Color(0xFFD6B3FF), Color(0xFF5B3F9B), Color(0xFF150D28)),
)

/** CSS `linear-gradient(165deg, c0, c1 55%, c2)`: the gradient line runs through the centre and spans |w sin a| + |h cos a|. */
private class CssAngleGradient(private val degrees: Float, private val colors: List<Color>) : ShaderBrush() {
    override fun createShader(size: Size): android.graphics.Shader {
        val a = Math.toRadians(degrees.toDouble())
        val dx = sin(a).toFloat(); val dy = -cos(a).toFloat()
        val half = (abs(size.width * dx) + abs(size.height * dy)) / 2f
        val c = Offset(size.width / 2f, size.height / 2f)
        return LinearGradientShader(
            c - Offset(dx * half, dy * half), c + Offset(dx * half, dy * half), colors, listOf(0f, 0.55f, 1f),
        )
    }
}

/** Placeholder gradient with the poster (when there is one and it loads) on top. */
@Composable
private fun PosterArt(eventCode: String, url: String?, modifier: Modifier = Modifier) {
    var failed by remember(url) { mutableStateOf(false) }
    Box(modifier.background(CssAngleGradient(165f, Placeholders[Math.floorMod(eventCode.hashCode(), Placeholders.size)]))) {
        if (url != null && !failed) AsyncImage(url, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize(), onError = { failed = true })
    }
}

/** Two initials for a poster-less tile: the first letters of the first two words, or the first two letters of a single word. Never empty. */
internal fun monogramInitials(title: String): String {
    val words = title.trim().split(Regex("\\s+")).filter { w -> w.any { it.isLetterOrDigit() } }.map { w -> w.dropWhile { !it.isLetterOrDigit() } }
    fun first(w: String) = w.substring(0, w.offsetByCodePoints(0, 1))
    return when {
        words.isEmpty() -> "?"
        words.size == 1 -> words[0].let { w -> val a = first(w); val rest = w.substring(a.length); (a + rest.take(1)).uppercase() }
        else -> (first(words[0]) + first(words[1])).uppercase()
    }
}

/** Which of the [Placeholders] gradients a title gets: the same title always gets the same one. */
internal fun monogramPaletteIndex(title: String): Int = Math.floorMod(title.trim().lowercase().hashCode(), Placeholders.size)

/** A movie without a poster: two initials on a gradient picked from the title, with a small film icon in the corner. */
@Composable
internal fun MonogramTile(title: String, modifier: Modifier = Modifier, textSize: Int = 14) {
    Box(modifier.background(CssAngleGradient(165f, Placeholders[monogramPaletteIndex(title)]))) {
        Text(monogramInitials(title), Modifier.align(Alignment.Center).testTag("monogram-initials").opticalCentred(textSize.sp), color = Color(0xFFF4F1EC), fontWeight = FontWeight.Bold, fontSize = textSize.sp, maxLines = 1)
        Icon(SymbolIcons.Movie, contentDescription = null, tint = Color(0xB3F4F1EC), modifier = Modifier.align(Alignment.BottomEnd).padding(3.dp).size(12.dp))
    }
}

/** Step 1 content: search with its dropdown, the now-showing and coming-soon rows, and the language chips. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MovieStep(state: CreateState, vm: CreateViewModel) {
    var query by rememberSaveable { mutableStateOf("") }
    var focused by remember { mutableStateOf(false) }
    val focus = LocalFocusManager.current
    val chosen = state.draft.movie?.title
    // The field shows the chosen title; that is not a new search.
    LaunchedEffect(query) { if (query != chosen) { delay(400); vm.search(query) } }

    val showDropdown = focused && query != chosen
    val searching = query.isNotBlank()
    val tileW = tileWidth()
    val fieldBottom = remember { mutableIntStateOf(0) }
    SearchField(
        query, "Search movies", { query = it }, { focused = it },
        Modifier.testTag("movie-search").onGloballyPositioned { fieldBottom.intValue = (it.positionInWindow().y + it.size.height).toInt() },
    )
    CompositionLocalProvider(LocalDropdownTop provides fieldBottom) {
    AnimatedVisibility(
        showDropdown && (if (searching) true else state.topMovies.isNotEmpty()),
        enter = fadeIn(tween(150)), exit = fadeOut(tween(100)),
    ) {
        Dropdown(state, vm, query) { m ->
            query = m?.title ?: query
            focus.clearFocus()
            if (m != null) vm.selectMovie(m) else vm.useTypedQuery(query)
        }
    }
    }

    val picked = state.draft.movie
    val inRows = picked != null && state.listings?.let { l -> (l.nowShowing + l.comingSoon).any { it.eventCode == picked.eventCode } } == true
    if (picked != null && !inRows) SelectedMovieCard(picked, state) { query = ""; vm.clearMovie() }

    if (state.listingsLoading) {
        SectionLabel("Now showing")
        Row(Modifier.padding(horizontal = SidePad), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            repeat(3) { Box(Modifier.size(tileW, tileW * TallRatio).clip(TileShape).background(LocalSeatCueTokens.current.card).testTag("skeleton")) }
        }
    } else if (state.listings == null) {
        MoviesFailed(vm::retryListings)
    } else {
        PosterRow("Now showing", state.listings.nowShowing, tileW, tileW * TallRatio, state, vm)
        PosterRow("Coming soon", state.listings.comingSoon, tileW, tileW * ShortRatio, state, vm)
    }

    run {
        SectionLabel("Language")
        FlowRow(
            Modifier.fillMaxWidth().padding(start = SidePad, end = SidePad, bottom = 15.dp),
            horizontalArrangement = Arrangement.spacedBy(9.dp), verticalArrangement = Arrangement.spacedBy(9.dp),
        ) {
            MockChip("Any", state.draft.languages.isEmpty(), vm::anyLanguage)
            state.editionLanguages.forEach { l -> MockChip(l, l in state.draft.languages, { vm.toggleLanguage(l) }) }
        }
        if (state.editionsFailed) InlineErrorRow("Couldn't load languages", vm::retryEditions, Modifier.padding(bottom = 6.dp))
    }
}

/** Top ten on focus; search results (each with a thumbnail) while typing; "Use ... as typed" last and smaller. [onPick] gets null for the typed row. */
@Composable
private fun Dropdown(state: CreateState, vm: CreateViewModel, query: String, onPick: (Movie?) -> Unit) {
    val t = LocalSeatCueTokens.current
    val typing = query.isNotBlank()
    val movies = if (typing) state.searchResults.orEmpty() else state.topMovies
    val notFound = typing && isValidMovieQuery(query) && !state.searching && state.searchResults?.isEmpty() == true && state.queryError == null
    // The not-found state carries its own "use as typed" button, so the pinned footer steps aside (never two at once).
    val showTyped = typing && isValidMovieQuery(query) && !state.searching && !notFound
    val maxList = rememberDropdownMaxHeight(reserve = if (showTyped) TypedRowHeight else 0.dp)
    // With the keyboard up the not-found card has ~230 dp above it: drop its icon so the "use as typed" button stays in view.
    val imeUp = WindowInsets.ime.getBottom(LocalDensity.current) > 0
    Box(Modifier.padding(bottom = 15.dp)) {
        HairlineCard {
            Column(Modifier.heightIn(max = maxList).verticalScroll(rememberScrollState()).testTag("movie-dropdown")) {
                movies.forEach { m -> key(m.eventCode) { MovieRow(m, state, vm, state.draft.movie?.eventCode == m.eventCode) { onPick(m) } } }
                if (typing && state.searching && movies.isEmpty()) Text("Searching…", Modifier.padding(horizontal = 15.dp, vertical = 12.dp), color = Contrast.ensure(t.muted, t.bg), fontSize = 14.sp)
                state.queryError?.let { Text(it, Modifier.padding(horizontal = 15.dp, vertical = 12.dp), color = t.warning, fontSize = 14.sp) }
                if (notFound) NotFoundState(query.trim(), { onPick(null) }, Modifier.testTag("not-found-state"), compact = imeUp)
                // As tall as the pinned footer, so the last result row can scroll fully clear of it.
                if (showTyped && movies.isNotEmpty()) Spacer(Modifier.fillMaxWidth().height(TypedRowHeight).testTag("dropdown-end-pad"))
            }
            // Pinned under the scrolling list so it is always in view: last, and smaller than the movie rows.
            if (showTyped) Box(Modifier.fillMaxWidth().height(1.dp).background(t.hairline))
            if (showTyped) Row(
                Modifier.fillMaxWidth().testTag("typed-row").clickable { onPick(null) }.height(TypedRowHeight).padding(horizontal = 15.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Icon(SymbolIcons.Edit, contentDescription = null, tint = Contrast.ensure(t.muted, t.card), modifier = Modifier.size(18.dp).testTag("typed-row-icon"))
                Text("Use \"${query.trim()}\" as typed", color = Contrast.ensure(t.muted, t.card), fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

private val TypedRowHeight = 46.dp

/**
 * The list may grow down to the top of the keyboard. The keyboard height is read once it has settled (not every animation frame),
 * and the card's top is read when it is placed; with no keyboard the list stops at 336 dp.
 */
@OptIn(FlowPreview::class)
@Composable
internal fun rememberDropdownMaxHeight(reserve: Dp): Dp {
    val density = LocalDensity.current
    val ime = WindowInsets.ime
    var imePx by remember { mutableIntStateOf(0) }
    LaunchedEffect(ime, density) { snapshotFlow { ime.getBottom(density) }.debounce(150).collect { imePx = it } }
    val windowH = LocalWindowInfo.current.containerSize.height
    val top = LocalDropdownTop.current.intValue
    if (imePx == 0 || top == 0) return 336.dp
    return with(density) { (windowH - imePx - top).toDp() - reserve - 12.dp }.coerceIn(96.dp, 336.dp)
}

/** Window-y of the search field's bottom edge, written by the step (movie, theatres) when the field is placed. */
internal val LocalDropdownTop = staticCompositionLocalOf { mutableIntStateOf(0) }

@Composable
private fun MovieRow(m: Movie, state: CreateState, vm: CreateViewModel, selected: Boolean, onClick: () -> Unit) {
    val t = LocalSeatCueTokens.current
    LaunchedEffect(m.eventCode) { if (m.posterUrl == null) vm.requestPoster(m.eventCode) }
    Row(
        Modifier.fillMaxWidth().testTag("movie-row").clickable(role = Role.Button, onClick = onClick).padding(horizontal = 15.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        val poster = m.posterUrl ?: state.posters[m.eventCode]
        val thumb = Modifier.size(34.dp, 48.dp).clip(RoundedCornerShape(8.dp)).testTag("movie-thumb")
        if (poster == null) MonogramTile(m.title, thumb, textSize = 12) else PosterArt(m.eventCode, poster, thumb)
        Text(
            m.title, Modifier.weight(1f), color = if (selected) Contrast.ensure(t.accent, t.card.compositeOver(t.bg)) else t.text,
            fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun MoviesFailed(onRetry: () -> Unit) {
    val t = LocalSeatCueTokens.current
    Column(Modifier.padding(horizontal = SidePad)) {
        Text("Couldn't load movies", color = t.warning, fontSize = 16.sp)
        Text(
            "Retry", Modifier.testTag("movies-retry").heightIn(min = 48.dp).clickable(role = Role.Button, onClick = onRetry).wrapContentHeight(Alignment.CenterVertically).padding(end = 24.dp),
            color = Contrast.ensure(t.accent, t.bg), fontSize = 16.sp, fontWeight = FontWeight.Bold,
        )
    }
}

@Composable
private fun PosterRow(title: String, movies: List<Movie>, width: Dp, height: Dp, state: CreateState, vm: CreateViewModel) {
    if (movies.isEmpty()) return
    SectionLabel(title)
    // 3 dp above and 12 dp below leave room for the selected ring and glow, which the row would otherwise clip.
    LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(start = SidePad, end = SidePad, top = 3.dp, bottom = 12.dp)) {
        items(movies, key = { it.eventCode }) { m ->
            LaunchedEffect(m.eventCode) { if (m.posterUrl == null) vm.requestPoster(m.eventCode) }
            MovieTile(m, m.posterUrl ?: state.posters[m.eventCode], width, height, state.draft.movie?.eventCode == m.eventCode) { vm.selectMovie(m) }
        }
    }
}

/** Mock tile: art, a scrim over the lower half, the title (one line, ellipsis) over the scrim; selected = accent ring and glow. */
@Composable
private fun MovieTile(m: Movie, url: String?, width: Dp, height: Dp, selected: Boolean, onClick: () -> Unit) {
    val t = LocalSeatCueTokens.current
    Box(
        Modifier.size(width, height).testTag("poster-${m.eventCode}")
            .then(if (selected) Modifier.shadow(14.dp, TileShape, clip = false, ambientColor = t.accent.copy(alpha = 0.4f), spotColor = t.accent.copy(alpha = 0.4f)) else Modifier)
            .drawBehind {
                if (selected) {
                    val w = 3.dp.toPx()
                    drawRoundRect(t.accent, Offset(-w / 2, -w / 2), Size(size.width + w, size.height + w), CornerRadius(18.dp.toPx() + w / 2), style = Stroke(w))
                }
            }
            .clip(TileShape).background(t.card)
            .border(1.5.dp, t.accent.copy(alpha = 0.12f), TileShape)
            .clickable(role = Role.Button, onClick = onClick).semantics { this.selected = selected },
    ) {
        PosterArt(m.eventCode, url, Modifier.fillMaxSize())
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.45f to Color.Transparent, 1f to Color(0xE60A0F0E))))
        Text(
            m.title, Modifier.align(Alignment.BottomStart).padding(start = 9.dp, end = 9.dp, bottom = 7.6.dp).testTag("poster-title-${m.eventCode}"),
            color = Color(0xFFE6EEEB), fontFamily = t.titleFamily, fontWeight = FontWeight.Bold, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
    }
}

/** "Selected" card under the search field for a movie picked from search that no poster row shows: poster or monogram, title, "Language · year", check badge and a clear button. */
@Composable
private fun SelectedMovieCard(m: Movie, state: CreateState, onClear: () -> Unit) {
    val t = LocalSeatCueTokens.current
    val muted = Contrast.ensure(t.muted, t.bg)
    val poster = m.posterUrl ?: state.posters[m.eventCode]
    val detail = listOfNotNull(state.editionLanguages.takeIf { it.isNotEmpty() }?.joinToString(", "), state.releaseDate?.year?.toString()).joinToString(" · ")
    Row(
        Modifier.fillMaxWidth().padding(start = SidePad, end = SidePad, bottom = 15.dp).testTag("selected-card").cardSurface(RoundedCornerShape(18.dp)).padding(12.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        val art = Modifier.size(48.dp, 72.dp).clip(RoundedCornerShape(10.dp)).testTag("selected-art")
        if (poster == null) MonogramTile(m.title, art, textSize = 16) else PosterArt(m.eventCode, poster, art)
        Column(Modifier.weight(1f)) {
            Text("Selected", color = muted, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            Text(m.title, color = t.text, fontFamily = t.titleFamily, fontWeight = FontWeight.Bold, fontSize = 16.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.testTag("selected-title"))
            if (detail.isNotEmpty()) Text(detail, color = muted, fontSize = 13.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp).testTag("selected-detail"))
        }
        Box(Modifier.size(22.dp).background(Color.White, CircleShape), contentAlignment = Alignment.Center) {
            Icon(SymbolIcons.Check, contentDescription = null, tint = Color(0xFF0A0F0E), modifier = Modifier.size(16.dp))
        }
        Box(
            Modifier.size(48.dp).clip(CircleShape).testTag("selected-clear").clickable(role = Role.Button, onClick = onClear).semantics { contentDescription = "Clear selected movie" },
            contentAlignment = Alignment.Center,
        ) { Icon(SymbolIcons.Close, contentDescription = null, tint = muted, modifier = Modifier.size(20.dp)) }
    }
}
