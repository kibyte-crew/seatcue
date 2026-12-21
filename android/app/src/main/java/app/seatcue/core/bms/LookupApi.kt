package app.seatcue.core.bms

import app.seatcue.core.model.FatalBmsException
import app.seatcue.core.model.TransientBmsException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

private val CITY_ALIASES = mapOf("bangalore" to "bengaluru", "calcutta" to "kolkata")
private const val DETAILS_TTL_MS = 24 * 60 * 60 * 1000L
/** A city's listings are fresh for 15 min; up to 6 h old they are shown at once while a refresh runs; older ones are fetched first and kept (up to a week) only as a fallback. */
internal const val LISTINGS_FRESH_MS = 15 * 60 * 1000L
internal const val LISTINGS_BACKGROUND_MAX_MS = 6 * 60 * 60 * 1000L
internal const val LISTINGS_MAX_STALE_MS = 7 * 24 * 60 * 60 * 1000L
private val SLUG = Regex("[a-z0-9-]+")
private const val MAX_VENUE_REQUESTS = 10
private const val MOVIE_DAY_REUSE_MS = 60_000L
private val IST = ZoneId.of("Asia/Kolkata")

internal fun normalize(text: String) = text.lowercase().replace(Regex("\\s+"), " ").trim()
internal fun words(text: String) = normalize(text).split(Regex("[^\\p{L}\\p{N}]+")).filter { it.isNotEmpty() }
private fun containsWords(text: String, query: String): Boolean {
    val haystack = normalize(text)
    return words(query).all { haystack.contains(it) }
}

private fun JsonElement?.str(): String? = (this as? JsonPrimitive)?.takeIf { it.isString }?.content
private fun JsonElement?.obj() = this as? JsonObject
private fun JsonElement?.arr() = this as? JsonArray

/** Port of the lookups in bmsapi.js (cities, theatres, movies, editions, planned formats) plus posters, release dates and listings. */
class LookupApi(
    private val http: BmsHttp,
    private val baseUrl: HttpUrl = "https://in.bookmyshow.com".toHttpUrl(),
    private val cacheDir: File? = null,
    private val clock: () -> Long = System::currentTimeMillis,
    /** Runs the background refresh of a stale listing; null refreshes in the caller instead. */
    private val refreshScope: CoroutineScope? = null,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    private class CacheEntry(val fetchedAt: Long, val posterUrl: String?, val releaseDate: LocalDate?, val full: Boolean, val landscapeUrl: String? = null)

    private val cache = ConcurrentHashMap<String, CacheEntry>()
    private var regionLists: Pair<List<JsonObject>, List<JsonObject>>? = null

    private fun url(path: String, vararg query: Pair<String, String>): String =
        baseUrl.newBuilder().addPathSegments(path).apply { query.forEach { (k, v) -> addQueryParameter(k, v) } }.build().toString()

    private fun today(): String =
        Instant.ofEpochMilli(clock()).atZone(IST).toLocalDate().format(DateTimeFormatter.BASIC_ISO_DATE)

    private fun json(body: String): JsonObject =
        (try { Json.parseToJsonElement(body) } catch (e: Exception) { null }) as? JsonObject
            ?: throw TransientBmsException("response is not a JSON object")

    private suspend fun <T> api(url: String, city: City?, parse: (JsonObject) -> T): T =
        http.fetchBms(url, Family.LOOKUP, { full ->
            BmsHeaders.api(city?.regionCode ?: DEFAULT_REGION_CODE, full, city?.slug ?: DEFAULT_REGION_SLUG)
        }) { parse(json(it)) }

    private suspend fun <T> page(url: String, parse: (String) -> T): T =
        http.fetchBms(url, Family.PAGE, { BmsHeaders.page(it) }, parse = parse)

    // ---- Cities ----

    private suspend fun regionLists(): Pair<List<JsonObject>, List<JsonObject>> = regionLists ?: api(url("api/explore/v1/discover/regions"), null) { data ->
        val bms = data["BookMyShow"].obj()
        val top = bms?.get("TopCities").arr() ?: throw FatalBmsException("unexpected response from the BookMyShow regions API")
        fun valid(a: JsonArray?) = a.orEmpty().mapNotNull { it.obj() }
            .filter { it["RegionCode"].str() != null && it["RegionName"].str() != null && it["RegionSlug"].str() != null }
        valid(top) to valid(bms?.get("OtherCities").arr())
    }.also { regionLists = it }

    private suspend fun regions(): List<JsonObject> = regionLists().let { it.first + it.second }

    /** Every region BookMyShow lists: the top cities in its order, then the others by name; one entry per slug. Throws when the list can't be loaded. */
    suspend fun cities(): List<City> {
        val (top, other) = regionLists()
        return (top + other.sortedBy { normalize(it["RegionName"].str()!!) })
            .map { City(it["RegionName"].str()!!, it["RegionSlug"].str()!!, it["RegionCode"].str()!!) }
            .distinctBy { it.slug }
    }

    private fun cityNames(c: JsonObject): List<String> =
        (listOfNotNull(c["RegionName"].str(), c["RegionSlug"].str()) + (c["Alias"].arr()?.mapNotNull { it.str() } ?: emptyList())).map(::normalize)

    suspend fun resolveCity(name: String): City {
        val wanted = normalize(name).let { CITY_ALIASES[it] ?: it }
        val cities = regions()
        val found = cities.firstOrNull { wanted in cityNames(it) }
        if (found != null) return City(found["RegionName"].str()!!, found["RegionSlug"].str()!!, found["RegionCode"].str()!!)
        val close = cities.filter { c -> cityNames(c).any { it.contains(wanted) || wanted.contains(it) } }.map { it["RegionName"].str()!! }
        throw FatalBmsException("Unknown city \"$name\"" + if (close.isNotEmpty()) ". Did you mean: ${close.take(10).joinToString(", ")}?" else "")
    }

    // ---- Theatres ----

    private fun extractObject(text: String, start: Int): String {
        var depth = 0; var inString = false; var escaped = false
        for (i in start until text.length) {
            val ch = text[i]
            if (inString) {
                if (escaped) escaped = false else if (ch == '\\') escaped = true else if (ch == '"') inString = false
            } else if (ch == '"') inString = true
            else if (ch == '{') depth++
            else if (ch == '}' && --depth == 0) return text.substring(start, i + 1)
        }
        throw TransientBmsException("page has no complete __INITIAL_STATE__")
    }

    private fun parseVenuesPage(html: String): List<Theatre> {
        val marker = Regex("""window\.__INITIAL_STATE__\s*=\s*""").find(html) ?: throw TransientBmsException("page has no __INITIAL_STATE__")
        val state = try { Json.parseToJsonElement(extractObject(html, marker.range.last + 1)).obj() } catch (e: TransientBmsException) { throw e } catch (e: Exception) { null }
            ?: throw TransientBmsException("cannot parse __INITIAL_STATE__")
        val queries = state["fetchVenuesListingApi"].obj()?.get("queries").obj()
        val venues = queries?.values.orEmpty().flatMap { it.obj()?.get("data").obj()?.get("venues").arr() ?: emptyList() }
        if (venues.isEmpty()) throw FatalBmsException("no theatres in the cinemas page")
        return venues.mapNotNull { v ->
            val o = v.obj() ?: return@mapNotNull null
            val code = o["VenueCode"].str()?.takeIf { it.isNotEmpty() }
            val n = o["VenueName"].str()?.takeIf { it.isNotEmpty() }
            if (code == null || n == null) return@mapNotNull null
            val dates = o["arrDates"].arr().orEmpty().mapNotNull { it.obj()?.get("ShowDateCode").str() }
            val formats = o["availableEventFormats"].str().orEmpty().split("|").map { it.trim() }.filter { it.isNotEmpty() }.toSet()
            Theatre(code, n, o["VenueAddress"].str().orEmpty(), dates, formats)
        }
    }

    /** The city's cinemas page; if it is unreadable, venue cards from search that are located in the city. */
    suspend fun theatres(city: City): TheatreList = try {
        TheatreList(page(url("${city.slug}/cinemas"), ::parseVenuesPage), false)
    } catch (e: TransientBmsException) {
        fallbackTheatres(city)
    } catch (e: FatalBmsException) {
        fallbackTheatres(city)
    }

    private suspend fun fallbackTheatres(city: City): TheatreList {
        val cards = searchCards(city, "${city.name} cinemas", "venues")
        val list = cards.filter { normalize(it["result-location"].str().orEmpty()).contains(normalize(city.name)) }
            .map { Theatre(it["identifier"].str()!!, it["result-title"].str()!!, it["result-location"].str().orEmpty()) }
        return TheatreList(list, true)
    }

    // ---- Movies ----

    private suspend fun searchCards(city: City, text: String, type: String): List<JsonObject> =
        api(url("api/v1/search/dynamic", "q" to words(text).joinToString(" "), "instant" to "true", "firstLoad" to "false"), city) { data ->
            val cards = data["data"].obj()?.get("widgets").obj()?.get("search-vi-v2-results").obj()
                ?.get("data").obj()?.get("cards").obj()?.get("data").arr()
                ?: throw FatalBmsException("unexpected response from the BookMyShow search API")
            cards.mapNotNull { it.obj()?.get("data").obj() }.filter {
                it["identifier"].str() != null && it["result-title"].str() != null &&
                    it["analytics"].obj()?.get("type").str() == type
            }
        }

    suspend fun searchMovies(city: City, text: String): List<Movie> =
        searchCards(city, text, "movies").filter { containsWords(it["result-title"].str()!!, text) }.map {
            Movie(
                it["identifier"].str()!!,
                it["analytics"].obj()?.get("entity_group").str()?.takeIf { g -> g.isNotEmpty() },
                it["result-title"].str()!!,
                it["result-icon"].str()?.takeIf { u -> u.isNotEmpty() },
            )
        }

    private fun collectChips(node: JsonElement?, out: MutableList<Edition>) {
        when (node) {
            is JsonArray -> node.forEach { collectChips(it, out) }
            is JsonObject -> {
                val cta = node["cta"].obj()
                val extra = cta?.get("additionalData").obj()
                val code = extra?.get("eventCode").str()
                if (cta?.get("type").str() == "formatSelector" && code != null && Regex("ET\\d+").matches(code)) {
                    out += Edition(code, node["title"].str().orEmpty(), extra?.get("language").str().orEmpty())
                }
                node.values.forEach { collectChips(it, out) }
            }
            else -> {}
        }
    }

    private class MovieDay(val key: String, val fetchedAt: Long, val editions: List<Edition>, val logos: VenueLogos)

    private var movieDay: MovieDay? = null
    private val movieDayLock = Mutex()

    /** The showtimes-by-event answer for the movie on [date], reused for [MOVIE_DAY_REUSE_MS] so editions and logos cost one request. */
    private suspend fun movieDay(city: City, eventCode: String, date: String?): MovieDay = movieDayLock.withLock {
        val d = date ?: today()
        val key = "${city.regionCode}|$eventCode|$d"
        movieDay?.takeIf { it.key == key && clock() - it.fetchedAt in 0 until MOVIE_DAY_REUSE_MS }?.let { return@withLock it }
        api(
            url(
                "api/movies-data/v5/showtimes-by-event/primary-dynamic",
                "etCodes" to eventCode, "dateCode" to d, "isDesktop" to "true",
                "regionCode" to city.regionCode, "xLocationShared" to "false", "memberId" to "", "lsId" to "",
                "subCode" to "", "appCode" to "WEB", "language" to "", "refEventCode" to "",
            ),
            city,
        ) { data ->
            val body = data["data"].obj()
            val widgets = body?.get("showtimeWidgets").arr() ?: throw FatalBmsException("unexpected response from the BookMyShow movie API for $eventCode")
            val chips = ArrayList<Edition>().also { collectChips(body?.get("bottomSheetData"), it) }
            val editions = chips.ifEmpty { singleEdition(body?.get("topStickyWidgets"), eventCode) }
            val byVenue = LinkedHashMap<String, String>(); val byChain = LinkedHashMap<String, String>()
            collectLogos(widgets, byVenue, byChain)
            val logos = VenueLogos(byVenue, byChain)
            MovieDay(key, clock(), editions, logos)
        }.also { movieDay = it }
    }

    /** With a single edition BookMyShow sends no language/format sheet, only the "Telugu  •  2D" line under the title. */
    private fun singleEdition(node: JsonElement?, eventCode: String): List<Edition> {
        val text = findSingleEditionText(node) ?: return emptyList()
        val parts = text.split("\u2022").map { it.trim() }
        return if (parts.size == 2 && parts.all { it.isNotEmpty() }) listOf(Edition(eventCode, parts[1], parts[0])) else emptyList()
    }

    private fun findSingleEditionText(node: JsonElement?): String? = when (node) {
        is JsonArray -> node.firstNotNullOfOrNull { findSingleEditionText(it) }
        is JsonObject ->
            if (node["styleId"].str() == "format-left-title") node["text"].str()
            else node.values.firstNotNullOfOrNull { findSingleEditionText(it) }
        else -> null
    }

    private fun collectLogos(node: JsonElement?, byVenue: MutableMap<String, String>, byChain: MutableMap<String, String>) {
        when (node) {
            is JsonArray -> node.forEach { collectLogos(it, byVenue, byChain) }
            is JsonObject -> {
                if (node["type"].str() == "venue-card") {
                    val extra = node["additionalData"].obj()
                    val code = extra?.get("venueCode").str()
                    val name = extra?.get("venueName").str()
                    val logo = findLogoUrl(node["header"])?.takeUnless(::isDefaultLogo)
                    if (logo != null) {
                        if (code != null) byVenue[code] = logo
                        if (name != null) byChain[chainKey(name)] = logo
                    }
                } else node.values.forEach { collectLogos(it, byVenue, byChain) }
            }
            else -> {}
        }
    }

    private fun findLogoUrl(node: JsonElement?): String? = when (node) {
        is JsonArray -> node.firstNotNullOfOrNull { findLogoUrl(it) }
        is JsonObject -> node["url"].str()?.takeIf { it.contains("/cinema-icon/") } ?: node.values.firstNotNullOfOrNull { findLogoUrl(it) }
        else -> null
    }

    /** The format and language chips BookMyShow lists for the movie on [date] (YYYYMMDD; null = today). */
    suspend fun editions(city: City, eventCode: String, date: String?): List<Edition> = movieDay(city, eventCode, date).editions

    private val logoCache = ConcurrentHashMap<String, String>()
    private val chainLogoCache = ConcurrentHashMap<String, String>()
    private var logosLoaded = false
    private fun logoFile() = cacheDir?.let { File(it, "venue-logos.json") }

    /** Venue code and chain -> logo URL for everything seen so far (kept in memory and on disk), after adding this movie's venues for today. */
    suspend fun venueLogos(city: City, eventCode: String): VenueLogos {
        val fresh = movieDay(city, eventCode, null).logos
        synchronized(logoCache) {
            if (!logosLoaded) {
                logosLoaded = true
                try {
                    logoFile()?.takeIf { it.exists() }?.let { f ->
                        val root = Json.parseToJsonElement(f.readText()).obj()
                        // The first version of the file was the venue map itself; the chain map came with "venues"/"chains".
                        val venues = root?.get("venues").obj() ?: root.takeIf { it?.containsKey("chains") != true }
                        venues?.forEach { (k, v) -> v.str()?.takeUnless(::isDefaultLogo)?.let { logoCache.putIfAbsent(k, it) } }
                        root?.get("chains").obj()?.forEach { (k, v) -> v.str()?.takeUnless(::isDefaultLogo)?.let { chainLogoCache.putIfAbsent(k, it) } }
                    }
                } catch (_: Exception) { /* a corrupt cache file is the same as none */ }
            }
            logoCache.putAll(fresh.byVenue)
            chainLogoCache.putAll(fresh.byChain)
            try {
                logoFile()?.let { f ->
                    f.parentFile?.mkdirs()
                    f.writeText(buildJsonObject {
                        put("venues", JsonObject(logoCache.mapValues { JsonPrimitive(it.value) }))
                        put("chains", JsonObject(chainLogoCache.mapValues { JsonPrimitive(it.value) }))
                    }.toString())
                }
            } catch (_: Exception) { /* the cache is best effort */ }
            return VenueLogos(HashMap(logoCache), HashMap(chainLogoCache))
        }
    }

    /** The event dimensions BookMyShow lists for the movie (e.g. "2D", "DOLBY CINEMA 2D"), from its page. */
    suspend fun plannedFormats(city: City, eventCode: String): List<String> =
        page(url("movies/${city.slug}/x/$eventCode")) { html ->
            val m = Regex(""""meta":\{"event":(\{[^{}]*\})""").find(html)
            val event = m?.let { try { Json.parseToJsonElement(it.groupValues[1]).obj() } catch (_: Exception) { null } }
                ?: throw TransientBmsException("movie page has no event metadata")
            val dims = event["eventDimension"].str() ?: throw FatalBmsException("movie page lists no event dimensions")
            dims.split(",").map { it.trim() }.filter { it.isNotEmpty() }
        }

    // ---- Posters and release dates ----

    private fun cacheFile(et: String) = cacheDir?.let { File(it, "$et.json") }

    private fun cached(et: String): CacheEntry? {
        val now = clock()
        return load(et)?.takeIf { now - it.fetchedAt in 0 until DETAILS_TTL_MS }
    }

    /** The entry whatever its age: a poster URL never changes, so an expired one still draws while the page is fetched again. */
    private fun load(et: String): CacheEntry? =
        cache[et] ?: cacheFile(et)?.let { f ->
            try {
                val o = Json.parseToJsonElement(f.readText()).obj()!!
                CacheEntry(
                    (o["fetchedAt"] as JsonPrimitive).content.toLong(), o["posterUrl"].str(),
                    o["releaseDate"].str()?.let(LocalDate::parse), // An entry saved before landscape art existed has no "landscapeUrl" key (JSON null = the page has none): not full, so refetched once.
                    (o["full"] as JsonPrimitive).content.toBoolean() && o.containsKey("landscapeUrl"), o["landscapeUrl"].str(),
                ).also { cache[et] = it }
            } catch (_: Exception) { null }
        }

    private fun store(et: String, entry: CacheEntry) {
        cache[et] = entry
        val f = cacheFile(et) ?: return
        try {
            f.parentFile?.mkdirs()
            f.writeText(buildJsonObject {
                put("fetchedAt", entry.fetchedAt); put("posterUrl", entry.posterUrl)
                put("releaseDate", entry.releaseDate?.toString()); put("full", entry.full)
                put("landscapeUrl", entry.landscapeUrl)
            }.toString())
        } catch (_: Exception) { /* the cache is best effort */ }
    }

    /** Poster and release date from the movie's page, cached 24 h per ET code. Posters of other movies on the page are cached too. */
    suspend fun movieDetails(city: City, eventCode: String): MovieDetails {
        val et = eventCode.uppercase()
        return withContext(ioDispatcher) {
            cached(et)?.takeIf { it.full }?.let { return@withContext MovieDetails(it.posterUrl, it.releaseDate, it.landscapeUrl) }
            val parsed = page(url("movies/${city.slug}/x/$et")) { MoviePageParser.parse(it, et) }
            val now = clock()
            for ((code, poster) in parsed.posters) {
                if (code != et && cached(code) == null) store(code, CacheEntry(now, poster, null, false))
            }
            store(et, CacheEntry(now, parsed.details.posterUrl, parsed.details.releaseDate, true, parsed.details.landscapeUrl))
            parsed.details
        }
    }

    /** Just the poster URL: one already known from any movie page (a page lists other movies' posters too), whatever its age, else the movie's own page. */
    suspend fun posterUrl(city: City, eventCode: String): String? =
        withContext(ioDispatcher) { load(eventCode.uppercase())?.posterUrl } ?: movieDetails(city, eventCode).posterUrl

    // ---- Listings ----

    private fun parseItemList(html: String): List<Pair<String, String>> {
        for (m in Regex("""<script[^>]*application/ld\+json[^>]*>(.*?)</script>""", RegexOption.DOT_MATCHES_ALL).findAll(html)) {
            val root = try { Json.parseToJsonElement(m.groupValues[1]).obj() } catch (_: Exception) { null } ?: continue
            if (root["@type"].str() != "ItemList") continue
            return root["itemListElement"].arr().orEmpty().mapNotNull { item ->
                val o = item.obj() ?: return@mapNotNull null
                val name = o["name"].str() ?: return@mapNotNull null
                val code = Regex("""/(ET\d+)""", RegexOption.IGNORE_CASE).find(o["url"].str().orEmpty())?.groupValues?.get(1)
                    ?: return@mapNotNull null
                name.replace("&amp;", "&").replace("&#39;", "'").replace("&quot;", "\"") to code.uppercase()
            }
        }
        throw TransientBmsException("page has no ItemList")
    }

    private suspend fun listing(path: String): List<Pair<String, String>>? = try {
        page(url(path), ::parseItemList)
    } catch (e: TransientBmsException) { null } catch (e: FatalBmsException) { null }

    /** Each page keeps its own fetch time, so a page that failed to refresh stays as old as its saved copy; [fetchedAt] is the older of the two. */
    private class ListingsEntry(
        val nowAt: Long, val soonAt: Long, val now: List<Pair<String, String>>, val soon: List<Pair<String, String>>,
    ) {
        val fetchedAt get() = minOf(nowAt, soonAt)
    }

    private val listingsCache = ConcurrentHashMap<String, ListingsEntry>()
    private val refreshing = ConcurrentHashMap<String, AtomicBoolean>()
    /** Null (memory only) for a slug that is not a plain file-name part. */
    private fun listingsFile(city: City) = cacheDir?.takeIf { SLUG.matches(city.slug) }?.let { File(it, "listings-${city.slug}.json") }

    private fun cachedListings(city: City): ListingsEntry? =
        listingsCache[city.slug] ?: listingsFile(city)?.let { f ->
            try {
                val o = Json.parseToJsonElement(f.readText()).obj()!!
                fun pairs(k: String) = o[k].arr()!!.map { e -> e.arr()!!.let { it[0].str()!! to it[1].str()!! } }
                val at = (o["fetchedAt"] as JsonPrimitive).content.toLong()
                fun at(k: String) = (o[k] as? JsonPrimitive)?.content?.toLongOrNull() ?: at
                ListingsEntry(at("nowAt"), at("soonAt"), pairs("now"), pairs("soon")).also { listingsCache[city.slug] = it }
            } catch (_: Exception) { null }
        }

    private fun storeListings(city: City, entry: ListingsEntry) {
        listingsCache[city.slug] = entry
        val f = listingsFile(city) ?: return
        var tmp: File? = null
        try {
            f.parentFile?.mkdirs()
            fun pairs(l: List<Pair<String, String>>) = JsonArray(l.map { JsonArray(listOf(JsonPrimitive(it.first), JsonPrimitive(it.second))) })
            tmp = File.createTempFile(f.name, ".tmp", f.parentFile) // unique, so concurrent writers cannot interleave
            tmp.writeText(buildJsonObject {
                put("fetchedAt", entry.fetchedAt); put("nowAt", entry.nowAt); put("soonAt", entry.soonAt); put("now", pairs(entry.now)); put("soon", pairs(entry.soon))
            }.toString())
            tmp.renameTo(f)
        } catch (_: Exception) { /* the cache is best effort */ }
        finally { tmp?.delete() }   // after a successful rename there is nothing left to delete; after a failed write or rename the unique temp file would otherwise stay
    }

    /** Posters come from the details cache at read time (any age), so a later poster lookup shows on the next read. */
    private fun movies(l: List<Pair<String, String>>) = l.map { (title, code) -> Movie(code, null, title, load(code)?.posterUrl) }

    private suspend fun toListings(e: ListingsEntry) = withContext(ioDispatcher) { Listings(movies(e.now), movies(e.soon)) }

    /**
     * Both explore pages fetched together; null when neither is usable. A page that failed is taken from the saved entry
     * (up to [LISTINGS_MAX_STALE_MS] old) with its old fetch time, and the merge is stored, so it still counts as stale and
     * is retried on the next call. A failed page with no saved copy is returned empty and the result is not stored.
     */
    private suspend fun fetchListings(city: City): ListingsEntry? = withContext(ioDispatcher) {
        coroutineScope {
            val now = async { listing("explore/movies-${city.slug}") }
            val soon = async { listing("explore/upcoming-movies-${city.slug}") }
            val n = now.await(); val s = soon.await()
            if (n == null && s == null) return@coroutineScope null
            val t = clock()
            val saved = cachedListings(city)
            fun usable(at: Long) = t - at in 0 until LISTINGS_MAX_STALE_MS
            val oldNow = saved?.takeIf { n == null && usable(it.nowAt) }
            val oldSoon = saved?.takeIf { s == null && usable(it.soonAt) }
            val entry = ListingsEntry(
                if (n != null) t else oldNow?.nowAt ?: t, if (s != null) t else oldSoon?.soonAt ?: t,
                n ?: oldNow?.now.orEmpty(), s ?: oldSoon?.soon.orEmpty(),
            )
            if ((n != null || oldNow != null) && (s != null || oldSoon != null)) storeListings(city, entry)
            entry
        }
    }

    /**
     * Now showing and coming soon from the explore pages' JSON-LD; null when neither page is usable. Cached per city:
     * fresh for [LISTINGS_FRESH_MS] (no request); up to [LISTINGS_BACKGROUND_MAX_MS] old, returned at once and refreshed in
     * the background (or here, with no [refreshScope]); older, fetched first, and the old copy (up to [LISTINGS_MAX_STALE_MS])
     * stands in only if that fails. Posters are null unless the details cache knows them.
     */
    suspend fun listings(city: City): Listings? {
        val hit = withContext(ioDispatcher) { cachedListings(city) }?.takeIf { clock() - it.fetchedAt in 0 until LISTINGS_MAX_STALE_MS }
        val age = hit?.let { clock() - it.fetchedAt }
        if (hit != null && age!! < LISTINGS_FRESH_MS) return toListings(hit)
        if (hit != null && age!! < LISTINGS_BACKGROUND_MAX_MS && refreshScope != null) {
            val flag = refreshing.getOrPut(city.slug) { AtomicBoolean(false) }
            if (flag.compareAndSet(false, true)) {
                refreshScope.launch {
                    try {
                        val current = listingsCache[city.slug]
                        if (current == null || clock() - current.fetchedAt !in 0 until LISTINGS_FRESH_MS) fetchListings(city)
                    } catch (e: CancellationException) { throw e } catch (_: Exception) { /* the stale copy keeps serving */ }
                }.invokeOnCompletion { flag.set(false) }
            }
            return toListings(hit)
        }
        return (fetchListings(city) ?: hit)?.let { toListings(it) }
    }

    // ---- Theatre formats ----

    private class FormatsEntry(val fetchedAt: Long, val formats: Set<String>)
    private val formatsCache = ConcurrentHashMap<String, FormatsEntry>()
    private fun formatsFile(code: String) = cacheDir?.let { File(it, "venue-formats2-${code.uppercase()}.json") }
    /** The cache file before screen names were stripped from formats; never read, removed once the new one is written. */
    private fun oldFormatsFile(code: String) = cacheDir?.let { File(it, "venue-${code.uppercase()}.json") }

    private fun cachedFormats(code: String): Set<String>? {
        val entry = formatsCache[code] ?: formatsFile(code)?.let { f ->
            try {
                val o = Json.parseToJsonElement(f.readText()).obj()!!
                FormatsEntry((o["fetchedAt"] as JsonPrimitive).content.toLong(), o["formats"].arr()!!.map { it.str()!! }.toSet())
                    .also { formatsCache[code] = it }
            } catch (_: Exception) { null }
        }
        return entry?.takeIf { clock() - it.fetchedAt in 0 until DETAILS_TTL_MS }?.formats
    }

    private fun storeFormats(code: String, formats: Set<String>) {
        val entry = FormatsEntry(clock(), formats)
        formatsCache[code] = entry
        val f = formatsFile(code) ?: return
        try {
            f.parentFile?.mkdirs()
            f.writeText(buildJsonObject {
                put("fetchedAt", entry.fetchedAt)
                put("formats", JsonArray(formats.map { JsonPrimitive(it) }))
            }.toString())
            oldFormatsFile(code)?.delete()
        } catch (_: Exception) { /* the cache is best effort */ }
    }

    /** Distinct non-empty screen attributes over the venue's open dates, any movie: at most 10 byvenue requests. */
    private suspend fun screenFormats(theatre: Theatre): Set<String> {
        cachedFormats(theatre.code)?.let { return it }
        val formats = LinkedHashSet<String>()
        val seen = HashSet<String>()
        var requests = 0
        var queue: List<String> = theatre.openDates
        if (queue.isEmpty()) {
            // No cinemas-page dates (search fallback): today's byvenue answer names the open dates.
            val day = venueApi.day(theatre.code, today())
            requests++; seen += day.date
            day.shows.mapTo(formats) { it.attributes.trim() }
            queue = day.openDates
        }
        for (date in queue) {
            if (requests >= MAX_VENUE_REQUESTS) break
            if (!seen.add(date)) continue
            venueApi.day(theatre.code, date).shows.mapTo(formats) { it.attributes.trim() }
            requests++
        }
        formats.remove("")
        return formats.also { storeFormats(theatre.code, it) }
    }

    /**
     * What the theatre offers (spec 5.7): its screen formats (show attributes over its open dates, cached 24 h)
     * plus its edition formats reduced with [app.seatcue.core.match.FormatChips.editionBase].
     * Errors from byvenue propagate to the caller and nothing is cached.
     */
    suspend fun theatreFormats(theatre: Theatre): Set<String> =
        screenFormats(theatre) + theatre.editionFormats.mapNotNull(app.seatcue.core.match.FormatChips::editionBase)

    // ---- Theatre format hint ----

    private val venueApi by lazy { venueShowsApi(http, baseUrl.toString()) }

    /**
     * Port of checkTheatre in formats.js: does the theatre list a show whose screen attribute contains [format]
     * over its open dates (at most 10 requests)? NEVER_LISTED only if every open date was looked at.
     */
    suspend fun theatreFormatHint(venueCode: String, format: String): FormatHint {
        val wanted = normalize(format)
        var requests = 0
        val seen = HashSet<String>()
        var anyShows = false
        var openDates: List<String> = emptyList()
        var next: String? = today()
        try {
            while (next != null && requests < MAX_VENUE_REQUESTS) {
                val date: String = next
                val day = venueApi.day(venueCode, date)
                requests++
                seen += date
                if (requests == 1) openDates = day.openDates
                if (day.shows.isNotEmpty()) anyShows = true
                if (day.shows.any { normalize(it.attributes).contains(wanted) }) return FormatHint.LISTS_FORMAT
                next = openDates.firstOrNull { it !in seen }
            }
        } catch (e: TransientBmsException) {
            return FormatHint.UNKNOWN
        } catch (e: FatalBmsException) {
            return FormatHint.UNKNOWN
        }
        return if (anyShows && openDates.all { it in seen }) FormatHint.NEVER_LISTED else FormatHint.UNKNOWN
    }
}
