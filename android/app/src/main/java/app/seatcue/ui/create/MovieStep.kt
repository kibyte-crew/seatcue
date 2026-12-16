package app.seatcue.ui.create

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.seatcue.core.bms.Movie
import app.seatcue.ui.motion.SkeletonCard
import app.seatcue.ui.theme.LocalSeatCueTokens
import coil3.compose.AsyncImage
import kotlinx.coroutines.delay

/** Step 1: city, search, the now-showing and coming-soon rows, and language chips. */
@Composable
fun MovieStep(state: CreateState, vm: CreateViewModel) {
    val t = LocalSeatCueTokens.current
    var query by rememberSaveable { mutableStateOf("") }
    var pickingCity by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(query) { delay(400); vm.search(query) }
    val city = state.draft.city
    Column(Modifier.fillMaxWidth()) {
        Text(
            city?.let { "${it.name} ▾" } ?: "Choose city ▾",
            Modifier.clip(RoundedCornerShape(50)).background(t.pillSecondaryBg).clickable { pickingCity = !pickingCity }.padding(horizontal = 12.dp, vertical = 8.dp).testTag("city-chip"),
            color = t.pillSecondaryText, fontSize = 12.sp,
        )
        if (pickingCity) CityPicker(state, vm) { pickingCity = false }
        if (city == null && !state.listingsLoading && !pickingCity) Notice("Choose your city first.")
        OutlinedTextField(
            query, { query = it }, Modifier.fillMaxWidth().padding(top = 12.dp).testTag("movie-search"), singleLine = true,
            label = { Text("Search for a movie") }, isError = state.queryError != null, supportingText = state.queryError?.let { e -> { Text(e) } },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search), keyboardActions = KeyboardActions(onSearch = { vm.search(query) }),
        )
        val results = state.searchResults
        if (results != null) {
            if (state.searching) SkeletonCard(Modifier.padding(top = 8.dp))
            results.forEach { m -> MovieRow(m.title, state.draft.movie?.eventCode == m.eventCode) { vm.selectMovie(m) } }
            if (!state.searching && isValidMovieQuery(query)) MovieRow("Use \"${query.trim()}\" as typed", state.draft.movie == null && state.draft.movieQuery == query.trim()) { vm.useTypedQuery(query) }
        }
        if (state.draft.hasMovie) Text("Chosen: ${state.draft.title}", Modifier.padding(top = 10.dp), color = t.accent, fontWeight = FontWeight.Bold)
        if (state.listingsLoading) {
            SectionLabel("Now showing"); SkeletonCard(Modifier.testTag("skeleton")); SkeletonCard(Modifier.padding(top = 8.dp).testTag("skeleton"))
        } else if (state.listings == null) {
            Notice("Couldn't load the movie lists. Search by name instead.")
        } else {
            PosterRow("Now showing", state.listings.nowShowing, state, vm)
            PosterRow("Coming soon", state.listings.comingSoon, state, vm)
        }
        if (state.draft.hasMovie) {
            SectionLabel("Language")
            ChipFlow {
                SelectChip("Any", state.draft.languages.isEmpty(), vm::anyLanguage)
                state.editionLanguages.forEach { l -> SelectChip(l, l in state.draft.languages, { vm.toggleLanguage(l) }) }
            }
        }
    }
}

@Composable
private fun MovieRow(label: String, selected: Boolean, onClick: () -> Unit) {
    val t = LocalSeatCueTokens.current
    Text(
        label, Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 14.dp), maxLines = 1, overflow = TextOverflow.Ellipsis,
        color = if (selected) t.accent else t.text, fontSize = 16.sp,
    )
}

@Composable
private fun PosterRow(title: String, movies: List<Movie>, state: CreateState, vm: CreateViewModel) {
    if (movies.isEmpty()) return
    SectionLabel(title)
    LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        items(movies, key = { it.eventCode }) { m ->
            val url = m.posterUrl ?: state.posters[m.eventCode]
            LaunchedEffect(m.eventCode) { if (m.posterUrl == null) vm.requestPoster(m.eventCode) }
            MovieTile(m.title, url, state.draft.movie?.eventCode == m.eventCode) { vm.selectMovie(m) }
        }
    }
}

/** A poster (or the generated title card when there is none or it fails to load) that selects the movie. */
@Composable
private fun MovieTile(title: String, posterUrl: String?, selected: Boolean, onClick: () -> Unit) {
    val t = LocalSeatCueTokens.current
    var failed by remember(posterUrl) { mutableStateOf(false) }
    val shape = RoundedCornerShape(t.cornerCard)
    Box(
        Modifier.size(width = 110.dp, height = 165.dp).clip(shape).background(t.card.compositeOver(t.bg))
            .border(if (selected) 2.dp else 1.dp, if (selected) t.accent else t.hairline, shape).clickable(onClick = onClick),
    ) {
        if (posterUrl == null || failed) {
            val tint = (t.glow.firstOrNull()?.color ?: t.accent).copy(alpha = 0.45f)
            Box(
                Modifier.fillMaxSize().background(Brush.linearGradient(listOf(tint.compositeOver(t.bg), t.accent.copy(alpha = 0.18f).compositeOver(t.bg), t.bg))).padding(8.dp),
                contentAlignment = Alignment.Center,
            ) { Text(title, color = t.text, textAlign = TextAlign.Center, maxLines = 5, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall) }
        } else {
            AsyncImage(posterUrl, contentDescription = title, contentScale = ContentScale.Crop, modifier = Modifier.size(width = 110.dp, height = 165.dp), onError = { failed = true })
        }
    }
}

/** Type a city, look it up, make it the default. Changing it clears the theatre, format, date, show and seat choices. */
@Composable
private fun CityPicker(state: CreateState, vm: CreateViewModel, onClose: () -> Unit) {
    var text by rememberSaveable { mutableStateOf("") }
    // Closes itself once the lookup succeeded: the chip then shows the new city name.
    val before = remember { state.draft.city }
    LaunchedEffect(state.draft.city) { if (state.draft.city != before) onClose() }
    Column(Modifier.fillMaxWidth().padding(top = 8.dp)) {
        OutlinedTextField(
            text, { text = it }, Modifier.fillMaxWidth().testTag("city-input"), singleLine = true, label = { Text("City") },
            isError = state.cityError != null, supportingText = state.cityError?.let { e -> { Text(e) } },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done), keyboardActions = KeyboardActions(onDone = { vm.changeCity(text) }),
        )
        PrimaryButton(if (state.cityChanging) "Looking up…" else "Use this city", { vm.changeCity(text) }, Modifier.padding(top = 8.dp).testTag("city-apply"), enabled = !state.cityChanging && text.isNotBlank())
    }
}
