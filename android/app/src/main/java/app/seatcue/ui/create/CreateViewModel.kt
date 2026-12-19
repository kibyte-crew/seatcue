package app.seatcue.ui.create

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import app.seatcue.AppGraph
import app.seatcue.TAG
import app.seatcue.appGraph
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
import app.seatcue.core.bms.isDefaultLogo
import app.seatcue.core.bms.monogramFor
import app.seatcue.core.bms.seedLogoFor
import app.seatcue.core.match.FormatChip
import app.seatcue.core.match.FormatChips
import app.seatcue.core.match.SeatMatcher
import app.seatcue.core.match.ShowMatcher
import app.seatcue.core.model.AlertSpec
import app.seatcue.core.model.RowRange
import app.seatcue.core.model.SeatLayout
import app.seatcue.core.model.SeatPreference
import app.seatcue.core.model.Show
import app.seatcue.core.model.SoldOutBmsException
import app.seatcue.core.model.TimeChips
import app.seatcue.core.model.TimeWindow
import app.seatcue.core.model.TransientBmsException
import app.seatcue.core.model.VenueDay
import app.seatcue.service.ServiceController
import app.seatcue.ui.city.CityListState
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class Step { MOVIE, THEATRES, SHOW, SEATS, REVIEW }
enum class TimeChip { ANY, MORNING, AFTERNOON, EVENING, NIGHT, CUSTOM }

private val NAMED_CHIPS = listOf(
    TimeChip.MORNING to TimeChips.MORNING, TimeChip.AFTERNOON to TimeChips.AFTERNOON,
    TimeChip.EVENING to TimeChips.EVENING, TimeChip.NIGHT to TimeChips.NIGHT,
)
private val DEFAULT_CUSTOM = TimeWindow(LocalTime.of(18, 0), LocalTime.of(21, 0))

/** Stored windows back to chips by equality; any window that is not one of the named ones is the Custom window. */
fun timeChipsFor(windows: List<TimeWindow>): Pair<Set<TimeChip>, TimeWindow?> {
    val chips = LinkedHashSet<TimeChip>()
    var custom: TimeWindow? = null
    for (w in windows) {
        val named = NAMED_CHIPS.firstOrNull { it.second == w }
        if (named != null) chips += named.first else { chips += TimeChip.CUSTOM; custom = w }
    }
    return chips to custom
}

/** True when [q] has at least one letter or digit: "", "  " and "?!" are not movie names. */
fun isValidMovieQuery(q: String) = ShowMatcher.normalizeTitle(q).isNotEmpty()

internal const val DEFAULT_SEATS_NEEDED = 2

/** Everything the user has chosen so far; [toSpec] is non-null only when the alert can be saved. */
data class Draft(
    val city: City? = null, val movie: Movie? = null, val movieQuery: String = "",
    val languages: Set<String> = emptySet(), val theatres: List<Theatre> = emptyList(),
    val format: String? = null, val dates: Set<LocalDate> = emptySet(),
    val timeChips: Set<TimeChip> = emptySet(), val custom: TimeWindow? = null,
    val fixedShow: Show? = null,
    /** The marked seats (no size cap). Stored N is 1-6; while [neededTouched] is false it follows the marked count. */
    val seatsNeeded: Int = DEFAULT_SEATS_NEEDED, val neededTouched: Boolean = false, val together: Boolean = false, val centre: Boolean = false,
    val rows: RowRange? = null, val category: String? = null, val pickedSeatIds: Set<String> = emptySet(),
    val watchSeats: Boolean = true, val includeAccessible: Boolean = false,
) {
    val title: String get() = movie?.title ?: movieQuery
    val hasMovie: Boolean get() = isValidMovieQuery(movieQuery)
    val windows: List<TimeWindow>
        get() = NAMED_CHIPS.filter { it.first in timeChips }.map { it.second } + listOfNotNull(custom.takeIf { TimeChip.CUSTOM in timeChips })
    val theatreNames: Map<String, String> get() = theatres.associate { it.code to it.name }

    /** Whether the user has chosen anything (the city alone, which starts as their default, is not a choice): leaving then asks first. */
    val hasChoices: Boolean
        get() = movie != null || hasMovie || languages.isNotEmpty() || theatres.isNotEmpty() || format != null || dates.isNotEmpty() ||
            timeChips.isNotEmpty() || custom != null || fixedShow != null ||
            seatsNeeded != DEFAULT_SEATS_NEEDED || neededTouched || together || centre || rows != null || category != null ||
            pickedSeatIds.isNotEmpty() || !watchSeats || includeAccessible

    /** Marks only mean something on a fixed show's map. */
    private val marked: Set<String>? get() = pickedSeatIds.takeIf { it.isNotEmpty() && fixedShow != null }

    /** The most seats the stepper may ask for: at most as many as are marked, at most 6. */
    val maxSeatsNeeded: Int get() = marked?.let { minOf(6, it.size) } ?: 6

    /** What the alert will need: N, but never more than the marked seats can give (N of 1 marked seat could never be met). */
    val seatsNow: Int get() = minOf(seatsNeeded, maxSeatsNeeded).coerceIn(1, 6)

    internal fun toPref() = SeatPreference(
        count = seatsNow, together = together, rows = rows, centre = centre, category = category,
        pickedSeatIds = marked, watchSeats = watchSeats, includeAccessible = includeAccessible,
    )

    internal fun baseSpec(c: City) = AlertSpec(
        city = c.slug, regionCode = c.regionCode, movieQuery = movieQuery, movieTitle = title, eventGroup = movie?.eventGroup,
        format = format, languages = languages,
        venueCodes = fixedShow?.let { listOf(it.venueCode) } ?: theatres.map { it.code },
        dates = fixedShow?.let { listOf(it.date) } ?: dates.sorted().map { it.format(DateTimeFormatter.BASIC_ISO_DATE) },
        windows = windows, fixedShow = fixedShow, seats = toPref(), eventCode = movie?.eventCode,
    )

    /** Needs a movie, a city, at least one theatre and a date (a fixed show brings its own date). */
    fun toSpec(): AlertSpec? {
        val c = city ?: return null
        if (!hasMovie || theatres.isEmpty() || (fixedShow == null && dates.isEmpty())) return null
        return baseSpec(c)
    }
}

/** What one theatre offers: still loading, known, or the lookup failed (that theatre only). */
sealed interface TheatreFormats {
    data object Loading : TheatreFormats
    data class Ready(val formats: Set<String>) : TheatreFormats
    data object Unavailable : TheatreFormats
}

/** Which ticked theatres (venue codes) offer a format: listing it, known to lack it, or not known yet (loading or failed). */
data class FormatFit(val listing: Set<String>, val notListing: Set<String>, val unknown: Set<String>)

/** Splits the ticked theatres by whether they offer [format] (a raw chip label, matched the way the chips are built). */
fun CreateState.formatFit(format: String): FormatFit {
    val offering = formatChips.firstOrNull { it.label == format }?.venueCodes.orEmpty()
    val ticked = draft.theatres.map { it.code }
    val known = ticked.filter { formats[it] is TheatreFormats.Ready }
    return FormatFit(
        listing = known.filter { it in offering }.toSet(),
        notListing = known.filter { it !in offering }.toSet(),
        unknown = ticked.filter { it !in known }.toSet(),
    )
}

/**
 * The chip that reads as selected. With a map: the preset whose area equals the marked set (none marked = Any seat). Without one: from the
 * preference flags, as the alert will have them.
 */
fun CreateState.selectedPreset(): SeatPreset? {
    val d = draft
    val layout = layout
    if (layout == null || d.fixedShow == null) return when {
        d.centre -> SeatPreset.Centre
        d.rows != null -> SeatPreset.Rows(d.rows.from, d.rows.to)
        d.category != null -> SeatPreset.Category(d.category)
        else -> SeatPreset.AnySeat
    }
    val marked = d.pickedSeatIds
    if (marked.isEmpty()) return SeatPreset.AnySeat
    val all = d.includeAccessible
    presetChosen?.takeIf { SeatSelection.area(layout, it, all) == marked }?.let { return it }
    if (SeatSelection.presetCentre(layout, all) == marked) return SeatPreset.Centre
    SeatSelection.chips(layout).filterIsInstance<SeatPreset.Category>().firstOrNull { SeatSelection.presetCategory(layout, it.name, all) == marked }?.let { return it }
    return SeatSelection.rowsMarked(layout, marked, all)
}

/** [checked] of [total] theatre-dates were looked at. */
data class Coverage(val checked: Int, val total: Int)

/** Theatre-date pairs, all selected theatres for the first date, then the next date and so on. */
internal fun probePairs(venues: List<String>, dates: List<String>): List<Pair<String, String>> =
    dates.flatMap { d -> venues.map { it to d } }

/** The Review step's one Stage 1 check. */
sealed interface ReviewCheck {
    data object Idle : ReviewCheck
    data object Checking : ReviewCheck
    data class Live(val shows: Int) : ReviewCheck
    data object None : ReviewCheck
    data object Failed : ReviewCheck
}

/** What the Review check saw free right now among the seats the alert is about (the alert will not ring for them, design 5.4.1). */
sealed interface OpenNow {
    /** The marked seats that are free, in reading order. */
    data class Marked(val seats: List<String>) : OpenNow
    /** An "Any seat" alert (nothing marked) and seats are free. */
    data object AnySeat : OpenNow
}

/**
 * What the Review step says is open right now in [layout] for [pref]: null unless the free seats of the alert satisfy the match by themselves
 * (as many as Seats needed, adjacent when Together; the engine's own [SeatMatcher] rules), because seats that cannot make a match would only
 * invite booking one seat the owner does not want alone. With seats marked it names the free marked seats; with nothing marked ("Any seat") it only says so.
 */
internal fun openNow(layout: SeatLayout, pref: SeatPreference): OpenNow? {
    if (SeatMatcher.match(layout, pref) == null) return null
    if (pref.pickedSeatIds.isNullOrEmpty()) return OpenNow.AnySeat
    return OpenNow.Marked(SeatSelection.sortedIds(SeatMatcher.candidates(layout, pref).map { it.id }))
}

/** What the current step still needs before Next works; null when nothing is missing or the step has no gate. */
fun CreateState.missingHint(): String? = when (step) {
    Step.MOVIE -> "Pick a movie".takeIf { !draft.hasMovie }
    Step.THEATRES -> when {
        draft.theatres.isEmpty() && draft.dates.isEmpty() -> "Pick a theatre and a date"
        draft.theatres.isEmpty() -> "Pick a theatre"
        draft.dates.isEmpty() -> "Pick a date"
        else -> null
    }
    else -> null
}

/** The marks, the lit preset and Seats needed as they were before "Clear". */
data class ClearedMarks(val marks: Set<String>, val seatsNeeded: Int, val neededTouched: Boolean, val preset: SeatPreset?)

data class CreateState(
    val step: Step = Step.MOVIE,
    val draft: Draft = Draft(),
    val listings: Listings? = null, val listingsLoading: Boolean = true,
    val posters: Map<String, String?> = emptyMap(),
    val searchResults: List<Movie>? = null, val searching: Boolean = false, val queryError: String? = null,
    val editionLanguages: List<String> = emptyList(), val releaseDate: LocalDate? = null,
    /** The movie's language lookup failed (the chips would otherwise offer only Any, silently). */
    val editionsFailed: Boolean = false,
    /** Logos learned from BookMyShow, filled after a movie is chosen. */
    val venueLogos: VenueLogos = VenueLogos(),
    val theatres: List<Theatre> = emptyList(), val theatresLoading: Boolean = true,
    val theatresFromSearch: Boolean = false, val theatresFailed: Boolean = false, val theatreQuery: String = "",
    val formats: Map<String, TheatreFormats> = emptyMap(),
    val listedShows: List<Show> = emptyList(), val listedLoading: Boolean = false, val listedFailed: Boolean = false,
    /** Some theatres' listed-shows lookups failed but others answered with shows: the list may be incomplete. */
    val listedPartial: Boolean = false,
    val layout: SeatLayout? = null, val layoutLoading: Boolean = false, val layoutFailed: Boolean = false, val layoutSoldOut: Boolean = false,
    /** What the last "Clear" took away, for the undo pill; null once undone, dismissed, timed out, or when anything marks a seat again. */
    val cleared: ClearedMarks? = null,
    /** The chip last tapped on the map, so two chips with the same area (a category that is one row) light the one the user tapped. */
    val presetChosen: SeatPreset? = null,
    val review: ReviewCheck = ReviewCheck.Idle,
    /** Set by the Review check of a fixed-show alert when seats it is about are free right now. */
    val reviewOpen: OpenNow? = null,
    /** Set when the 12-request cap cut the review check / the listed-shows probe short. */
    val reviewCoverage: Coverage? = null, val listedCoverage: Coverage? = null,
    /** The city sheet's list: fetched when the sheet opens, so it can still be loading or have failed. */
    val cities: CityListState = CityListState.Loading,
    val saving: Boolean = false, val saved: Boolean = false, val saveFailed: Boolean = false,
) {
    /** The first ten now-showing movies: what the search box offers on focus. */
    val topMovies: List<Movie> get() = listings?.nowShowing.orEmpty().take(10)

    /** The venue's own logo, else its chain's learned logo, else the built-in chain logo, else the chain's first letters. */
    fun logoFor(venueCode: String, venueName: String): TheatreMark {
        val chain = chainKey(venueName)
        val url = (venueLogos.byVenue[venueCode] ?: venueLogos.byChain[chain] ?: seedLogoFor(venueName))?.takeUnless(::isDefaultLogo)
        return if (url != null) TheatreMark.Logo(url) else TheatreMark.Monogram(monogramFor(venueName))
    }

    /** Format chips from the selected theatres whose formats are known (spec 5.7). Each chip's count is "N of [draft.theatres].size". */
    val formatChips: List<FormatChip>
        get() = FormatChips.build(
            draft.theatres.mapNotNull { t -> (formats[t.code] as? TheatreFormats.Ready)?.let { t.code to it.formats } }.toMap(),
        )

    /** Listed shows that also fit the chosen format and time windows. */
    val matchingListed: List<Show>
        get() {
            val spec = draft.baseSpec(draft.city ?: return emptyList()).copy(fixedShow = null)
            return listedShows.filter { ShowMatcher.matches(it, spec) }.sortedBy { it.startsAt }
        }

    val filteredTheatres: List<Theatre>
        get() {
            val words = theatreQuery.lowercase().split(Regex("\\s+")).filter { it.isNotEmpty() }
            return if (words.isEmpty()) theatres else theatres.filter { t -> words.all { (t.name + " " + t.address).lowercase().contains(it) } }
        }
}

/** Everything the Create flow needs from outside; [GraphBackend] wires it to the app. Fakes in tests. */
interface CreateBackend {
    suspend fun defaultCity(): City?
    suspend fun listings(city: City): Listings?
    suspend fun searchMovies(city: City, text: String): List<Movie>
    suspend fun movieDetails(city: City, eventCode: String): MovieDetails
    suspend fun editions(city: City, eventCode: String): List<Edition>
    suspend fun cities(): List<City>
    suspend fun venueLogos(city: City, eventCode: String): VenueLogos
    suspend fun theatres(city: City): TheatreList
    suspend fun setDefaultCity(city: City)
    suspend fun theatreFormats(theatre: Theatre): Set<String>
    suspend fun venueDay(venueCode: String, date: String): VenueDay
    suspend fun seatLayout(venueCode: String, sessionId: String): SeatLayout
    suspend fun create(spec: AlertSpec): Long
    /** Starts the watch service for the new alert (its first tick runs the Stage 1 check at once). */
    suspend fun syncService()
}

class GraphBackend(private val graph: AppGraph, private val context: Context) : CreateBackend {
    override suspend fun defaultCity() = graph.prefs.defaultCity.first()
    override suspend fun listings(city: City) = graph.lookupApi.listings(city)
    override suspend fun searchMovies(city: City, text: String) = graph.lookupApi.searchMovies(city, text)
    override suspend fun movieDetails(city: City, eventCode: String) = graph.lookupApi.movieDetails(city, eventCode)
    override suspend fun editions(city: City, eventCode: String) = graph.lookupApi.editions(city, eventCode, null)
    override suspend fun cities() = graph.lookupApi.cities()
    override suspend fun venueLogos(city: City, eventCode: String) = graph.lookupApi.venueLogos(city, eventCode)
    override suspend fun theatres(city: City) = graph.lookupApi.theatres(city)
    override suspend fun setDefaultCity(city: City) = graph.prefs.setDefaultCity(city)
    override suspend fun theatreFormats(theatre: Theatre) = graph.lookupApi.theatreFormats(theatre)
    override suspend fun venueDay(venueCode: String, date: String) = graph.uiVenueShowsApi.day(venueCode, date)
    override suspend fun seatLayout(venueCode: String, sessionId: String) = graph.uiSeatLayoutApi.layout(venueCode, sessionId)
    override suspend fun create(spec: AlertSpec) = graph.repository.create(spec)
    override suspend fun syncService() = ServiceController.syncFromStore(context)
}

private val IST = ZoneId.of("Asia/Kolkata")
private val ISO = DateTimeFormatter.BASIC_ISO_DATE

/** The next 14 days from [today], the chips of the dates row. */
fun dateOptions(today: LocalDate): List<LocalDate> = (0 until 14).map { today.plusDays(it.toLong()) }

private val DATE_CHIP_DAY = DateTimeFormatter.ofPattern("EEE d", java.util.Locale.ENGLISH)

/** One-line date chip text: "Thu 17", or "Sat 19 · Weekend" / "Fri 18 · Opening day" / "Thu 17 · Premiere" when [dateLabel] has a tag. */
fun dateChipLabel(date: LocalDate, releaseDate: LocalDate?): String =
    date.format(DATE_CHIP_DAY).let { day -> dateLabel(date, releaseDate)?.let { "$day · $it" } ?: day }

class CreateViewModel(
    private val backend: CreateBackend,
    private val scope: CoroutineScope,
    private val today: () -> LocalDate = { LocalDate.now(IST) },
    private val probeDebounceMs: Long = 400,
    private val log: (String) -> Unit = {},
) : ViewModel() {
    private val _state = MutableStateFlow(CreateState())
    val state: StateFlow<CreateState> = _state

    private var searchJob: Job? = null
    private var probeJob: Job? = null
    private var reviewJob: Job? = null
    private var layoutJob: Job? = null
    private var saveJob: Job? = null
    private val posterRequested = HashSet<String>()
    private val initJob: Job
    private var prefilled = false
    /** Theatres of a [prefill] that the city's list has not yet been loaded to resolve. */
    private var prefillTheatres: List<String>? = null
    /** byvenue answers for the life of this screen: toggling chips never refetches a theatre-date. Failures are not kept. */
    private val dayCache = java.util.concurrent.ConcurrentHashMap<Pair<String, String>, List<Show>>()

    private suspend fun day(venue: String, date: String): List<Show> =
        dayCache[venue to date] ?: backend.venueDay(venue, date).shows.also { dayCache[venue to date] = it }

    override fun onCleared() = scope.cancel()

    init {
        initJob = scope.launch {
            val city = try { backend.defaultCity() } catch (e: CancellationException) { throw e } catch (e: Exception) { null }
            _state.update { it.copy(draft = it.draft.copy(city = city)) }
            if (city == null) { _state.update { it.copy(listingsLoading = false, theatresLoading = false) }; return@launch }
            launch { loadListings(city) }
            launch { loadTheatres(city) }
        }
    }

    private suspend fun loadListings(city: City) {
        val l = try { backend.listings(city) } catch (e: CancellationException) { throw e } catch (e: Exception) { null }
        _state.update { it.copy(listings = l, listingsLoading = false) }
    }

    private suspend fun loadTheatres(city: City) {
        try {
            val list = backend.theatres(city)
            _state.update { it.copy(theatres = list.theatres, theatresFromSearch = list.fromSearchFallback, theatresLoading = false) }
            applyPrefillTheatres()
        } catch (e: CancellationException) { throw e } catch (e: Exception) {
            _state.update { it.copy(theatresFailed = true, theatresLoading = false) }
        }
    }

    /** Reloads the city's theatre list after a failure. */
    fun retryTheatres() {
        val city = _state.value.draft.city ?: return
        _state.update { it.copy(theatresLoading = true, theatresFailed = false) }
        scope.launch { loadTheatres(city) }
    }

    /**
     * Whenever the fixed show changes or goes away, seat ids marked on the old show's map and its layout go with it; a Seats needed
     * that was only following the marks goes back to its default.
     */
    private fun editDraft(f: (Draft) -> Draft) = _state.update { s ->
        val d = f(s.draft)
        if (d.fixedShow == s.draft.fixedShow) s.withDraft(d)
        else s.copy(
            draft = d.copy(pickedSeatIds = emptySet(), seatsNeeded = if (d.neededTouched) d.seatsNeeded else DEFAULT_SEATS_NEEDED),
            layout = null, layoutLoading = false, layoutFailed = false, layoutSoldOut = false, presetChosen = null, cleared = null,
        )
    }

    /** A new draft; if it marks different seats, the undo of a "Clear" is dropped (it would put back marks the user has since replaced). */
    private fun CreateState.withDraft(d: Draft) = copy(draft = d, cleared = cleared.takeIf { d.pickedSeatIds == draft.pickedSeatIds })

    // ---- City ----

    /** Loads the city list for the sheet; a list that is already there is kept. */
    fun loadCities() { if (_state.value.cities !is CityListState.Ready) retryCities() }

    fun retryCities() {
        _state.update { it.copy(cities = CityListState.Loading) }
        scope.launch {
            val result = try {
                CityListState.Ready(backend.cities())
            } catch (e: CancellationException) { throw e } catch (e: TransientBmsException) {
                CityListState.Failed("Couldn't load cities. Check your connection and try again.")
            } catch (e: Exception) {
                CityListState.Failed("Couldn't load cities. Try again.")
            }
            _state.update { it.copy(cities = result) }
        }
    }

    /** Makes [city] the default and drops every choice that depended on the old one (movie text is kept). */
    fun changeCity(city: City) {
        if (city == _state.value.draft.city) return
        switchCity(city)
        scope.launch { try { backend.setDefaultCity(city) } catch (e: CancellationException) { throw e } catch (e: Exception) { /* the choice still applies to this alert */ } }
    }

    /** [changeCity] without making it the default: the draft starts over in [city]. */
    private fun switchCity(city: City) {
        probeJob?.cancel(); reviewJob?.cancel(); layoutJob?.cancel()
        posterRequested.clear()
        _state.update {
            it.copy(
                draft = Draft(city = city, movie = null, movieQuery = it.draft.movieQuery.takeIf { _ -> it.draft.movie == null } ?: ""),
                listings = null, listingsLoading = true, posters = emptyMap(), searchResults = null, editionLanguages = emptyList(), editionsFailed = false, releaseDate = null,
                theatres = emptyList(), theatresLoading = true, theatresFromSearch = false, theatresFailed = false, theatreQuery = "",
                formats = emptyMap(), listedShows = emptyList(), listedLoading = false, listedPartial = false, listedCoverage = null,
                layout = null, layoutLoading = false, layoutFailed = false, layoutSoldOut = false, presetChosen = null, review = ReviewCheck.Idle, reviewOpen = null, reviewCoverage = null,
            )
        }
        scope.launch { loadListings(city) }
        scope.launch { loadTheatres(city) }
    }

    /** Reloads the movie lists after a failure. */
    fun retryListings() {
        val city = _state.value.draft.city ?: return
        _state.update { it.copy(listingsLoading = true) }
        scope.launch { loadListings(city) }
    }

    // ---- Step 1: movie ----

    /** Posters load lazily as tiles appear; a failure leaves the generated title card. */
    fun requestPoster(eventCode: String) {
        val city = _state.value.draft.city ?: return
        if (!posterRequested.add(eventCode)) return
        scope.launch {
            val url = try { backend.movieDetails(city, eventCode).posterUrl } catch (e: CancellationException) { throw e } catch (e: Exception) { null }
            _state.update { it.copy(posters = it.posters + (eventCode to url)) }
        }
    }

    fun search(text: String) {
        searchJob?.cancel()
        val q = text.trim()
        if (q.isEmpty()) { _state.update { it.copy(searchResults = null, searching = false, queryError = null) }; return }
        if (!isValidMovieQuery(q)) {
            _state.update { it.copy(searchResults = null, searching = false, queryError = "Type a movie name") }
            return
        }
        val city = _state.value.draft.city ?: return
        _state.update { it.copy(searching = true, queryError = null) }
        searchJob = scope.launch {
            val found = try { backend.searchMovies(city, q) } catch (e: CancellationException) { throw e } catch (e: Exception) { null }
            _state.update {
                if (found == null) it.copy(searching = false, searchResults = emptyList(), queryError = "Search is unavailable right now")
                else it.copy(searching = false, searchResults = found)
            }
        }
    }

    /** Uses [text] itself as the movie name (for a movie search does not find). False, and nothing changes, when it is empty or only punctuation. */
    fun useTypedQuery(text: String): Boolean {
        val q = text.trim()
        if (!isValidMovieQuery(q)) { _state.update { it.copy(queryError = "Type a movie name") }; return false }
        editDraft { it.copy(movie = null, movieQuery = q, languages = emptySet(), fixedShow = null) }
        _state.update { it.copy(queryError = null, editionLanguages = emptyList(), editionsFailed = false, releaseDate = null) }
        refreshListed()
        return true
    }

    /** Drops the chosen movie (the Selected card's ×); the draft goes back to no movie and no typed name. */
    fun clearMovie() {
        editDraft { it.copy(movie = null, movieQuery = "", languages = emptySet(), fixedShow = null) }
        _state.update { it.copy(queryError = null, editionLanguages = emptyList(), editionsFailed = false, releaseDate = null) }
        refreshListed()
    }

    fun selectMovie(movie: Movie) {
        editDraft { it.copy(movie = movie, movieQuery = movie.title, languages = emptySet(), fixedShow = null) }
        _state.update { it.copy(queryError = null, editionLanguages = emptyList(), editionsFailed = false, releaseDate = null) }
        val city = _state.value.draft.city ?: return
        loadEditions(city, movie)
        scope.launch {
            val logos = try { backend.venueLogos(city, movie.eventCode) } catch (e: CancellationException) { throw e } catch (e: Exception) { VenueLogos() }
            _state.update { it.copy(venueLogos = VenueLogos(it.venueLogos.byVenue + logos.byVenue, it.venueLogos.byChain + logos.byChain)) }
        }
        scope.launch {
            val release = try { backend.movieDetails(city, movie.eventCode).releaseDate } catch (e: CancellationException) { throw e } catch (e: Exception) { null }
            _state.update { if (it.draft.movie == movie) it.copy(releaseDate = release) else it }
        }
        refreshListed()
    }

    /** The alert's city with its display name from the city list; the slug stands in when the list can't be had. */
    private suspend fun cityNamed(spec: AlertSpec): City {
        val listed = (_state.value.cities as? CityListState.Ready)?.cities
            ?: try { backend.cities() } catch (e: CancellationException) { throw e } catch (e: Exception) { emptyList() }
        return listed.firstOrNull { it.slug == spec.city } ?: City(spec.city, spec.city, spec.regionCode)
    }

    /**
     * "Watch again": starts this draft from an ended alert's choices (movie, theatres, format, languages, time window and seat choices) with
     * the dates cleared (they have passed), and opens at the theatres and dates step. Only the first call counts. The theatres are those of the
     * alert's city that the city's list still offers; the city itself is the alert's, whatever the default city is (the default is not changed).
     */
    fun prefill(spec: AlertSpec) {
        if (prefilled) return
        prefilled = true
        scope.launch {
            initJob.join()
            if (_state.value.draft.city?.slug != spec.city) switchCity(cityNamed(spec))
            val movie = spec.eventCode?.let { Movie(it, spec.eventGroup, spec.movieTitle, null) }
            if (movie != null) selectMovie(movie) else useTypedQuery(spec.movieQuery)
            val (chips, custom) = timeChipsFor(spec.windows)
            val seats = spec.seats
            editDraft {
                it.copy(
                    languages = spec.languages, format = spec.format, timeChips = chips, custom = custom, seatsNeeded = seats.count, neededTouched = true,
                    together = seats.together, centre = seats.centre, rows = seats.rows, category = seats.category, watchSeats = seats.watchSeats,
                    includeAccessible = seats.includeAccessible,
                )
            }
            _state.update { it.copy(step = Step.THEATRES) }
            prefillTheatres = spec.venueCodes
            applyPrefillTheatres()
        }
    }

    /** Ticks the prefill's theatres once the city's list is there (a code the list no longer has is dropped). */
    private fun applyPrefillTheatres() {
        val codes = prefillTheatres ?: return
        val s = _state.value
        if (s.theatresLoading) return
        prefillTheatres = null
        val chosen = codes.mapNotNull { c -> s.theatres.firstOrNull { it.code == c } }
        editDraft { it.copy(theatres = chosen) }
        chosen.forEach(::loadFormats)
        refreshListed()
    }

    private fun loadEditions(city: City, movie: Movie) {
        _state.update { it.copy(editionsFailed = false) }
        scope.launch {
            val langs = try { backend.editions(city, movie.eventCode).map { e -> e.language }.filter { l -> l.isNotBlank() }.distinct() }
            catch (e: CancellationException) { throw e }
            catch (e: Exception) { log("Couldn't load the languages of ${movie.eventCode}: ${e.message ?: e.javaClass.simpleName}"); null }
            _state.update { if (it.draft.movie == movie) it.copy(editionLanguages = langs.orEmpty(), editionsFailed = langs == null) else it }
        }
    }

    /** Looks the chosen movie's languages up again after a failure. */
    fun retryEditions() {
        val s = _state.value
        loadEditions(s.draft.city ?: return, s.draft.movie ?: return)
    }

    /** Looks a ticked theatre's formats up again after a failure. */
    fun retryFormats(code: String) {
        _state.value.draft.theatres.firstOrNull { it.code == code }?.let(::loadFormats)
    }

    fun toggleLanguage(language: String) {
        editDraft { it.copy(languages = if (language in it.languages) it.languages - language else it.languages + language, fixedShow = null) }
        refreshListed()
    }

    fun anyLanguage() { editDraft { it.copy(languages = emptySet(), fixedShow = null) }; refreshListed() }

    // ---- Step 2: theatres, format, dates, time ----

    fun setTheatreQuery(q: String) = _state.update { it.copy(theatreQuery = q) }

    fun toggleTheatre(code: String) {
        val s = _state.value
        val existing = s.draft.theatres.firstOrNull { it.code == code }
        if (existing != null) {
            editDraft { it.copy(theatres = it.theatres - existing, fixedShow = null) }
        } else {
            val theatre = s.theatres.firstOrNull { it.code == code } ?: return
            editDraft { it.copy(theatres = it.theatres + theatre, fixedShow = null) }
            loadFormats(theatre)
        }
        dropFormatIfGone()
        refreshListed()
    }

    private fun loadFormats(theatre: Theatre) {
        if (_state.value.formats[theatre.code] is TheatreFormats.Ready) return
        _state.update { it.copy(formats = it.formats + (theatre.code to TheatreFormats.Loading)) }
        scope.launch {
            val result = try {
                TheatreFormats.Ready(backend.theatreFormats(theatre) + theatre.editionFormats.mapNotNull(FormatChips::editionBase))
            } catch (e: CancellationException) { throw e } catch (e: Exception) { TheatreFormats.Unavailable }
            _state.update { it.copy(formats = it.formats + (theatre.code to result)) }
            dropFormatIfGone()
        }
    }

    /** A chosen format that no selected theatre offers any more is dropped back to Any. */
    private fun dropFormatIfGone() {
        val s = _state.value
        val f = s.draft.format ?: return
        val chips = s.formatChips
        val stillLoading = s.draft.theatres.any { s.formats[it.code] is TheatreFormats.Loading }
        if (!stillLoading && chips.none { it.label == f }) editDraft { it.copy(format = null) }
    }

    fun selectFormat(label: String?) {
        editDraft { it.copy(format = label.takeIf { l -> l != it.format }, fixedShow = null) }
    }

    fun toggleDate(date: LocalDate) {
        editDraft { it.copy(dates = if (date in it.dates) it.dates - date else it.dates + date, fixedShow = null) }
        refreshListed()
    }

    fun toggleTimeChip(chip: TimeChip) {
        editDraft { d ->
            when {
                chip == TimeChip.ANY -> d.copy(timeChips = emptySet(), custom = null, fixedShow = null)
                chip in d.timeChips -> d.copy(timeChips = d.timeChips - chip, custom = d.custom.takeIf { chip != TimeChip.CUSTOM }, fixedShow = null)
                chip == TimeChip.CUSTOM -> d.copy(timeChips = d.timeChips + chip, custom = d.custom ?: DEFAULT_CUSTOM, fixedShow = null)
                else -> d.copy(timeChips = d.timeChips + chip, fixedShow = null)
            }
        }
    }

    fun setCustomWindow(window: TimeWindow?) {
        editDraft {
            if (window == null) it.copy(timeChips = it.timeChips - TimeChip.CUSTOM, custom = null, fixedShow = null)
            else it.copy(timeChips = it.timeChips + TimeChip.CUSTOM, custom = window, fixedShow = null)
        }
    }

    /** Looks for shows of the movie on the selected dates (today when none) at the selected theatres: the "Listed" badges and step 3's list. Best effort. */
    fun retryListed() = refreshListed()

    private fun refreshListed() {
        probeJob?.cancel()
        val d = _state.value.draft
        val city = d.city
        if (city == null || !d.hasMovie || d.theatres.isEmpty()) { _state.update { it.copy(listedShows = emptyList(), listedLoading = false, listedFailed = false, listedPartial = false, listedCoverage = null) }; return }
        _state.update { it.copy(listedLoading = true, listedFailed = false, listedPartial = false) }
        probeJob = scope.launch {
            delay(probeDebounceMs)
            val spec = d.baseSpec(city).copy(format = null, windows = emptyList(), fixedShow = null)
            val days = d.dates.ifEmpty { setOf(today()) }.sorted().map { it.format(ISO) }
            val all = probePairs(d.theatres.map { it.code }, days)
            val found = ArrayList<Show>()
            var failures = 0
            val failed = ArrayList<String>()
            for ((venue, date) in all.take(MAX_PROBES)) {
                try { found += day(venue, date).filter { ShowMatcher.matches(it, spec) } }
                catch (e: CancellationException) { throw e }
                catch (e: Exception) { failures++; failed += "$venue $date (${e.message ?: e.javaClass.simpleName})" /* a lookup that failed is reported: as a failure when nothing was found, else as a note */ }
            }
            if (failures > 0) log("Listed-shows lookup failed for $failures of ${minOf(all.size, MAX_PROBES)}: ${failed.joinToString()}")
            val coverage = Coverage(minOf(all.size, MAX_PROBES), all.size).takeIf { all.size > MAX_PROBES }
            _state.update {
                it.copy(
                    listedShows = found, listedLoading = false, listedFailed = failures > 0 && found.isEmpty(), listedPartial = failures > 0 && found.isNotEmpty(),
                    listedCoverage = coverage,
                )
            }
        }
    }

    // ---- Step 3 and 4 ----

    fun chooseShow(show: Show?) {
        editDraft { it.copy(fixedShow = show) }
        _state.update { it.copy(layout = null, layoutFailed = false, layoutSoldOut = false) }
    }

    private fun loadLayout() {
        layoutJob?.cancel()
        val show = _state.value.draft.fixedShow
        if (show == null) { _state.update { it.copy(layout = null, layoutLoading = false, layoutFailed = false, layoutSoldOut = false) }; return }
        _state.update { it.copy(layoutLoading = true, layoutFailed = false, layoutSoldOut = false) }
        layoutJob = scope.launch {
            var soldOut = false
            val layout = try { backend.seatLayout(show.venueCode, show.sessionId) } catch (e: CancellationException) { throw e } catch (e: Exception) { soldOut = e is SoldOutBmsException; null }
            _state.update { s -> if (s.draft.fixedShow == show) s.withLayout(layout, soldOut) else s }
        }
    }

    /**
     * The map arrived (or did not). Rows / Centre / category flags picked while there was no map become the marked area now: with a map
     * the chips are marks, and a flag the chips cannot show would be a hidden part of the alert. Flags that match no seat of this map stay flags:
     * an empty marked set would mean "any seat", an alert that rings for seats the user did not ask for.
     */
    private fun CreateState.withLayout(layout: SeatLayout?, soldOut: Boolean): CreateState {
        val s = copy(layout = layout, layoutLoading = false, layoutFailed = layout == null && !soldOut, layoutSoldOut = soldOut)
        val d = draft
        if (layout == null || (!d.centre && d.rows == null && d.category == null)) return s
        val area = SeatSelection.areaOfFlags(layout, d.rows, d.centre, d.category, d.includeAccessible)
        if (area.isEmpty()) return s
        return s.copy(draft = d.withMarks(area))
    }

    /** Seats needed: 1-6, however many seats are marked. Once touched it stays where the user put it. */
    fun setSeatsNeeded(n: Int) = editDraft { it.copy(seatsNeeded = n.coerceIn(1, 6), neededTouched = true) }
    fun toggleTogether() = editDraft { it.copy(together = !it.together) }
    /**
     * "Include wheelchair-accessible seats": what Centre, Rows and Category build the marked set from, and whether "Any seat" takes them. A preset that is lit on
     * the map is marked again with the new setting, so the chip stays the marked area; marks made by hand are left as they are (a marked seat always counts).
     */
    fun setIncludeAccessible(on: Boolean) = _state.update { s ->
        val d = s.draft.copy(includeAccessible = on)
        val layout = s.layout
        val lit = if (layout != null && d.fixedShow != null && on != s.draft.includeAccessible) s.selectedPreset() else null
        if (layout == null || lit == null || lit == SeatPreset.AnySeat) s.withDraft(d)
        else s.withDraft(d.withMarks(SeatSelection.area(layout, lit, on))).copy(presetChosen = lit)
    }
    fun setWatchSeats(on: Boolean) = editDraft { it.copy(watchSeats = on) }

    /**
     * A new marked set replaces the chips' flags (the marks are the area now). While N has not been touched it follows the count (1-6), and
     * goes back to its default when nothing is marked, so that taking the marks away, or tapping "Any seat" on an empty map, changes nothing else.
     */
    private fun Draft.withMarks(marks: Set<String>) = copy(
        pickedSeatIds = marks, centre = false, rows = null, category = null,
        seatsNeeded = when {
            neededTouched -> seatsNeeded
            marks.isEmpty() -> DEFAULT_SEATS_NEEDED
            else -> marks.size.coerceIn(1, 6)
        },
    )

    private fun editMarks(f: (Set<String>) -> Set<String>) = editDraft { if (it.fixedShow == null) it else it.withMarks(f(it.pickedSeatIds)) }

    /** Tap on a seat: marks it, or unmarks it when it is marked. Marks only exist on a show's map. */
    fun toggleSeat(id: String) = editMarks { if (id in it) it - id else it + id }

    /** What a drag marks ([mark] = true) or erases. [ids] come from [SeatSelection.rect]: real seats, never an aisle. */
    fun paint(ids: Set<String>, mark: Boolean) = editMarks { if (mark) it + ids else it - ids }

    /** Tap on a row letter: marks the whole row, or unmarks it when all of it is already marked. [rowIndex] is the row's place in layout order. */
    fun toggleRow(rowIndex: Int) {
        val row = SeatSelection.row(_state.value.layout ?: return, rowIndex)
        if (row.isEmpty()) return
        editMarks { if (it.containsAll(row)) it - row else it + row }
    }

    /**
     * A chip. With a map it replaces the marked set with the chip's area (Any seat clears); without one it sets the preference flags,
     * one chip at a time.
     */
    fun applyPreset(p: SeatPreset) = _state.update { s ->
        val d = s.draft
        val layout = s.layout
        if (layout != null && d.fixedShow != null) {
            s.withDraft(d.withMarks(SeatSelection.area(layout, p, d.includeAccessible))).copy(presetChosen = p.takeIf { it != SeatPreset.AnySeat })
        } else {
            val clear = d.copy(centre = false, rows = null, pickedSeatIds = emptySet())
            s.withDraft(when (p) {
                SeatPreset.Centre -> clear.copy(centre = true)
                is SeatPreset.Rows -> clear.copy(rows = RowRange(p.from, p.to))
                is SeatPreset.Category -> clear.copy(category = p.name)
                SeatPreset.AnySeat -> clear.copy(category = null)
            })
        }
    }

    fun selectedPreset(): SeatPreset? = _state.value.selectedPreset()

    /**
     * "Clear": empties the marked set, as Any seat does (Seats needed goes back to its default unless the user touched the stepper), and keeps what was
     * there for [undoClear]. Nothing happens when nothing is marked.
     */
    fun clearMarks() = _state.update { s ->
        val d = s.draft
        if (d.pickedSeatIds.isEmpty() || d.fixedShow == null) return@update s
        s.copy(
            draft = d.withMarks(emptySet()), presetChosen = null,
            cleared = ClearedMarks(d.pickedSeatIds, d.seatsNeeded, d.neededTouched, s.presetChosen),
        )
    }

    /** Puts back the marks, the lit preset and Seats needed (touched or not) exactly as "Clear" found them. */
    fun undoClear() = _state.update { s ->
        val c = s.cleared ?: return@update s
        s.copy(
            draft = s.draft.copy(pickedSeatIds = c.marks, seatsNeeded = c.seatsNeeded, neededTouched = c.neededTouched, centre = false, rows = null, category = null),
            presetChosen = c.preset, cleared = null,
        )
    }

    /** The undo pill went away (timed out or closed): the clear stays. */
    fun dismissUndo() = _state.update { it.copy(cleared = null) }

    fun setCategory(category: String?) = editDraft {
        val c = category?.takeIf { c -> c.isNotBlank() }
        it.copy(category = c, pickedSeatIds = emptySet())
    }

    // ---- Steps ----

    private fun canLeave(step: Step, d: Draft) = when (step) {
        Step.MOVIE -> d.hasMovie && d.city != null
        Step.THEATRES -> d.theatres.isNotEmpty() && d.dates.isNotEmpty()
        Step.SHOW, Step.SEATS -> true
        Step.REVIEW -> false
    }

    val canAdvance: Boolean get() = canLeave(_state.value.step, _state.value.draft)

    /** False (and nothing happens) when this step is incomplete or is the last. */
    fun next(): Boolean {
        val s = _state.value
        if (!canLeave(s.step, s.draft)) return false
        val to = Step.entries[s.step.ordinal + 1]
        _state.update { it.copy(step = to, cleared = null) }
        when (to) {
            Step.SEATS -> loadLayout()
            Step.REVIEW -> runReviewCheck()
            else -> {}
        }
        return true
    }

    /** False when already on the first step (the screen leaves). */
    fun back(): Boolean {
        val s = _state.value
        if (s.step == Step.MOVIE) return false
        reviewJob?.cancel()
        _state.update { it.copy(step = Step.entries[s.step.ordinal - 1], review = ReviewCheck.Idle, reviewOpen = null, cleared = null) }
        return true
    }

    /** Review's "edit" chips: jumps back to an earlier [step], leaving the Review check as [back] does (Next re-runs it). */
    fun goToStep(step: Step) {
        val s = _state.value
        if (step.ordinal >= s.step.ordinal) return
        reviewJob?.cancel()
        _state.update { it.copy(step = step, review = ReviewCheck.Idle, reviewOpen = null, cleared = null) }
    }

    // ---- Review ----

    /**
     * One Stage 1 pass over the chosen theatres and dates; for a fixed show, one look at its seats instead, to say which of the seats
     * the alert is about are free right now (it will not ring for them). A failure only changes the message; saving never depends on it.
     */
    fun runReviewCheck() {
        reviewJob?.cancel()
        val spec = _state.value.draft.toSpec() ?: return
        val fixed = spec.fixedShow
        if (fixed != null) {
            _state.update { it.copy(review = ReviewCheck.Live(1), reviewOpen = null) }
            if (spec.seats.watchSeats) reviewJob = scope.launch {
                // The map was loaded on the Seats step; look again, a seat may have been released or taken since. If that fails the loaded map is the best there is.
                val layout = try { backend.seatLayout(fixed.venueCode, fixed.sessionId) } catch (e: CancellationException) { throw e } catch (e: Exception) { _state.value.layout }
                _state.update { it.copy(reviewOpen = layout?.let { l -> openNow(l, spec.seats) }) }
            }
            return
        }
        _state.update { it.copy(review = ReviewCheck.Checking, reviewOpen = null, reviewCoverage = null) }
        reviewJob = scope.launch {
            var count = 0; var failed = false
            val all = probePairs(spec.venueCodes, spec.dates)
            for ((venue, date) in all.take(MAX_PROBES)) {
                try { count += day(venue, date).count { ShowMatcher.matches(it, spec) } }
                catch (e: CancellationException) { throw e } catch (e: Exception) { failed = true }
            }
            val coverage = Coverage(minOf(all.size, MAX_PROBES), all.size).takeIf { all.size > MAX_PROBES }
            _state.update { it.copy(reviewCoverage = coverage, review = if (count > 0) ReviewCheck.Live(count) else if (failed) ReviewCheck.Failed else ReviewCheck.None) }
        }
    }

    /** Creates the alert and starts the watch service; never waits on BookMyShow. */
    fun save() {
        val spec = _state.value.draft.toSpec() ?: return
        if (_state.value.saving || _state.value.saved) return
        _state.update { it.copy(saving = true, saveFailed = false) }
        saveJob = scope.launch {
            try {
                backend.create(spec)
                try { backend.syncService() } catch (e: CancellationException) { throw e } catch (e: Exception) { /* the next foreground visit, boot or alarm starts it */ }
                _state.update { it.copy(saving = false, saved = true) }
            } catch (e: CancellationException) { throw e } catch (e: Exception) {
                _state.update { it.copy(saving = false, saveFailed = true) }
            }
        }
    }

    companion object {
        /** Upper bound on byvenue requests for one probe or review check (the request queue spaces them 1 s apart anyway). */
        const val MAX_PROBES = 12

        fun factory(context: Context): ViewModelProvider.Factory {
            val app = context.applicationContext
            return viewModelFactory {
                initializer {
                    CreateViewModel(GraphBackend(app.appGraph, app), CoroutineScope(SupervisorJob() + Dispatchers.Default), log = { android.util.Log.w(TAG, it) })
                }
            }
        }
    }
}
