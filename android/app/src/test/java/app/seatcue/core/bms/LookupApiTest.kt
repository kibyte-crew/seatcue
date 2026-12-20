package app.seatcue.core.bms

import app.seatcue.core.model.FatalBmsException
import app.seatcue.core.model.TransientBmsException
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.time.LocalDate
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

class LookupApiTest {
    @get:Rule val tmp = TemporaryFolder()
    private fun fx(name: String) = javaClass.getResource("/fixtures/$name")!!.readText()

    /** path (without query) -> status/body; anything else 404. Each hit is recorded. */
    private val routes = HashMap<String, () -> MockResponse>()
    private val hits = ArrayList<String>()
    private val server = MockWebServer().apply {
        dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.url.encodedPath
                synchronized(hits) { hits += request.url.toString().substringAfter(request.url.host + ":" + request.url.port) }
                return routes[path]?.invoke() ?: MockResponse.Builder().code(404).build()
            }
        }
        start()
    }
    private var now = 1_800_000_000_000L // virtual clock: sleeping advances it
    private val queue = RequestQueue(clock = { now }, sleeper = { now += it })
    private fun api(
        cacheDir: java.io.File? = null,
        refreshScope: kotlinx.coroutines.CoroutineScope? = null,
    ) = LookupApi(BmsHttp(OkHttpClient(), queue), server.url("/"), cacheDir, { now }, refreshScope)
    private fun exploreHits() = synchronized(hits) { hits.count { it.startsWith("/explore/") } }
    private val hyd = City("Hyderabad", "hyderabad", "HYD")

    @After fun stop() = server.close()

    private fun serve(path: String, body: String, code: Int = 200) {
        routes[path] = { MockResponse.Builder().code(code).body(body).build() }
    }
    private fun serveFixtures() {
        serve("/api/explore/v1/discover/regions", fx("regions.json"))
        serve("/hyderabad/cinemas", fx("cinemas-hyderabad.html"))
        serve("/api/v1/search/dynamic", fx("search-hyderabad-idupu-kayitham.json"))
        serve("/api/movies-data/v5/showtimes-by-event/primary-dynamic", fx("movieday-hyderabad-ET00526528-20261216.json"))
        serve("/movies/hyderabad/x/ET00526528", fx("movie-page-hyderabad-ET00526528.html"))
        serve("/explore/movies-hyderabad", fx("movies-hyderabad.html"))
        serve("/explore/upcoming-movies-hyderabad", fx("upcoming-movies-hyderabad.html"))
        serve("/api/v3/mobile/showtimes/byvenue", fx("byvenue-ALUC-20261216.json"))
    }

    @Test fun resolveCityByNameSlugAndAlias() = runBlocking {
        serveFixtures()
        assertEquals(hyd, api().resolveCity("  HYDERABAD "))
        assertEquals(City("Mumbai", "mumbai", "MUMBAI"), api().resolveCity("bombay"))
    }

    @Test fun bangaloreAliasResolves() = runBlocking {
        serveFixtures()
        assertEquals(City("Bengaluru", "bengaluru", "BANG"), api().resolveCity("Bangalore"))
    }

    @Test fun unknownCitySuggestsClose() {
        serveFixtures()
        val e = assertThrows(FatalBmsException::class.java) { runBlocking { api().resolveCity("Hyderab") } }
        assertTrue(e.message!!, e.message!!.contains("Did you mean: Hyderabad"))
    }

    @Test fun theatresFromCinemasPage() = runBlocking {
        serveFixtures()
        val list = api().theatres(hyd)
        assertFalse(list.fromSearchFallback)
        assertTrue(list.theatres.size > 10)
        val aluc = list.theatres.first { it.code == "ALUC" }
        assertTrue(aluc.name, aluc.name.contains("ALLU"))
        assertTrue(list.theatres.all { it.code.isNotEmpty() && it.name.isNotEmpty() })
    }

    @Test fun cinemasPage403FallsBackToSearch() = runBlocking {
        serveFixtures()
        serve("/hyderabad/cinemas", "", 403)
        serve("/api/v1/search/dynamic", """{"data":{"widgets":{"search-vi-v2-results":{"data":{"cards":{"data":[
            {"data":{"identifier":"ALUC","result-title":"ALLU Cinemas: Kokapet","result-location":"Hyderabad","analytics":{"type":"venues"}}},
            {"data":{"identifier":"XXXX","result-title":"Elsewhere","result-location":"Pune","analytics":{"type":"venues"}}},
            {"data":{"identifier":"ET1","result-title":"A movie","analytics":{"type":"movies"}}}]}}}}}}""")
        val list = api().theatres(hyd)
        assertTrue(list.fromSearchFallback)
        assertEquals(listOf(Theatre("ALUC", "ALLU Cinemas: Kokapet", "Hyderabad")), list.theatres)
        assertEquals(2, hits.count { it.startsWith("/hyderabad/cinemas") })
    }

    @Test fun searchMoviesFiltersByTitleWords() = runBlocking {
        serveFixtures()
        val movies = api().searchMovies(hyd, "Idupu Kayitham")
        assertEquals(1, movies.size)
        val m = movies[0]
        assertEquals("ET00526528", m.eventCode); assertEquals("EG00527627", m.eventGroup)
        assertEquals("Idupu Kayitham", m.title)
        assertTrue(m.posterUrl!!.contains("et00526528"))
        assertTrue(api().searchMovies(hyd, "no such film").isEmpty())
        assertTrue(hits.any { it.contains("q=Idupu%20Kayitham".lowercase()) || it.contains("q=idupu%20kayitham") })
    }

    @Test fun editionsFromMovieDay() = runBlocking {
        serveFixtures()
        val eds = api().editions(hyd, "ET00526528", "20261216")
        assertTrue(eds.isNotEmpty())
        assertTrue(eds.contains(Edition("ET00526528", "2D", "Telugu")))
        assertTrue(eds.any { it.format == "EPIQ" })
        val hit = hits.single { it.contains("primary-dynamic") }
        assertTrue(hit, hit.contains("etCodes=ET00526528") && hit.contains("dateCode=20261216") && hit.contains("regionCode=HYD"))
    }

    @Test fun citiesListsTopThenOthers() = runBlocking<Unit> {
        serveFixtures()
        val regions = kotlinx.serialization.json.Json.parseToJsonElement(fx("regions.json")).jsonObject["BookMyShow"]!!.jsonObject
        val top = regions["TopCities"]!!.jsonArray.map { it.jsonObject["RegionSlug"]!!.jsonPrimitive.content }
        val others = regions["OtherCities"]!!.jsonArray.map { it.jsonObject["RegionSlug"]!!.jsonPrimitive.content }
        val cities = api().cities()
        assertEquals(top.first(), cities.first().slug)
        assertEquals(top, cities.take(top.size).map { it.slug })
        assertTrue(cities.map { it.slug }.containsAll(others))
        assertEquals(cities.size, cities.map { it.slug }.toSet().size)
        val rest = cities.drop(top.size).map { it.name.lowercase() }
        assertEquals(rest.sorted(), rest)
    }

    @Test fun citiesFailureSurfaces() {
        serve("/api/explore/v1/discover/regions", "", 500)
        assertThrows(TransientBmsException::class.java) { runBlocking { api().cities() } }
    }

    @Test fun venueLogosFromShowtimes() = runBlocking {
        serveFixtures()
        val base = "https://assets-in.bmscdn.com/moviesmaster/movies-showtimes/v4/cinema-icon/"
        val logos = api().venueLogos(hyd, "ET00526528").byVenue
        assertEquals(base + "amb.png", logos["AMBH"])
        assertEquals(base + "prasads.png", logos["PRHN"])
        assertEquals(base + "asian.png", logos["ACPM"])
        assertEquals(base + "A.jpg", logos["ALUC"])
    }

    @Test fun venueLogosLearnChainsAndSkipDefaults() = runBlocking {
        serveFixtures()
        val l = api().venueLogos(hyd, "ET00526528")
        val base = "https://assets-in.bmscdn.com/moviesmaster/movies-showtimes/v4/cinema-icon/"
        assertEquals(base + "pvr.png", l.byChain["pvr"])
        assertEquals(base + "inox.png", l.byChain["inox"])
        assertEquals(base + "asian.png", l.byChain["asian lakshmikala cinepride"])
        assertFalse(l.byChain.values.any(::isDefaultLogo))
        assertFalse(l.byVenue.values.any(::isDefaultLogo))
        assertNull(l.byChain["arjun 70mm"])
    }

    private fun oneCard(code: String, name: String, logo: String) = """{"data":{"showtimeWidgets":[{"type":"venue-card","additionalData":{"venueCode":"$code","venueName":"$name"},"header":{"url":"$logo/cinema-icon/x.png"}}]}}"""

    @Test fun learnedChainSurvivesReload() = runBlocking {
        serveFixtures()
        val dir = tmp.newFolder()
        api(dir).venueLogos(hyd, "ET00526528")
        // A new process: the server now answers a movie with one unrelated venue; the earlier chains come back from disk.
        serve("/api/movies-data/v5/showtimes-by-event/primary-dynamic", oneCard("XX", "Zed Cinemas: Somewhere", "https://x"))
        val l = api(dir).venueLogos(hyd, "ET00000002")
        assertTrue(l.byChain["pvr"]!!.endsWith("/pvr.png"))
        assertTrue(l.byChain["zed cinemas"]!!.endsWith("/x.png"))
        assertTrue(l.byVenue["AMBH"]!!.endsWith("/amb.png"))
    }

    @Test fun oldFlatLogoFileStillLoadsAndCorruptOneDoesNot() = runBlocking {
        val dir = tmp.newFolder()
        val f = java.io.File(dir, "venue-logos.json")
        f.writeText("""{"OLD":"https://x/cinema-icon/old.png","DEF":"https://x/cinema-icon/default.png"}""")
        serve("/api/movies-data/v5/showtimes-by-event/primary-dynamic", oneCard("XX", "Zed Cinemas: Somewhere", "https://x"))
        val l = api(dir).venueLogos(hyd, "ET00000003")
        assertEquals("https://x/cinema-icon/old.png", l.byVenue["OLD"])
        assertNull(l.byVenue["DEF"])
        f.writeText("{not json")
        assertEquals("https://x/cinema-icon/x.png", api(dir).venueLogos(hyd, "ET00000003").byVenue["XX"])
    }

    @Test fun venueLogosReuseEditionsResponse() = runBlocking {
        serveFixtures()
        val a = api()
        a.editions(hyd, "ET00526528", null)
        a.venueLogos(hyd, "ET00526528")
        assertEquals(1, hits.count { it.contains("primary-dynamic") })
    }

    @Test fun venueLogosPersistOnDisk() = runBlocking {
        serveFixtures()
        val dir = tmp.newFolder()
        api(dir).venueLogos(hyd, "ET00526528")
        serve("/api/movies-data/v5/showtimes-by-event/primary-dynamic", "", 500)
        val logos = try { api(dir).venueLogos(hyd, "ET00000001") } catch (e: TransientBmsException) { null }
        assertNull(logos) // the fetch itself still fails; the cache file is what the next success merges into
        assertTrue(java.io.File(dir, "venue-logos.json").readText().contains("amb.png"))
    }

    @Test fun singleEditionMovieListsItsLanguage() = runBlocking {
        // BookMyShow sends no language/format sheet when a movie has one edition: only the "Telugu  •  2D" line.
        serve("/api/movies-data/v5/showtimes-by-event/primary-dynamic", fx("movieday-hyderabad-ET00526528-20261217-single-edition.json"))
        assertEquals(listOf(Edition("ET00526528", "2D", "Telugu")), api().editions(hyd, "ET00526528", "20261217"))
    }

    @Test fun editionsDefaultDateIsTodayInIst() = runBlocking {
        serveFixtures()
        api().editions(hyd, "ET00526528", null)
        // 1_800_000_000_000 ms = 2027-01-15 08:00 UTC = 13:30 IST
        assertTrue(hits.single { it.contains("primary-dynamic") }.contains("dateCode=20270115"))
    }

    @Test fun editionsDefaultDateRollsOverAtIstMidnight() = runBlocking {
        serveFixtures()
        now = java.time.Instant.parse("2026-12-16T18:31:00Z").toEpochMilli() // 00:01 IST on the 17th
        api().editions(hyd, "ET00526528", null)
        assertTrue(hits.single { it.contains("primary-dynamic") }.contains("dateCode=20261217"))
    }

    @Test fun plannedFormatsFromMoviePage() = runBlocking {
        serveFixtures()
        assertEquals(listOf("2D", "EPIQ"), api().plannedFormats(hyd, "ET00526528"))
    }

    @Test fun movieDetailsFromFixture() = runBlocking {
        serveFixtures()
        val d = api().movieDetails(hyd, "ET00526528")
        assertEquals(LocalDate.of(2026, 12, 11), d.releaseDate)
        assertTrue(d.posterUrl!!.contains("et00526528"))
        assertTrue(d.posterUrl!!.contains("/thumbnail/xlarge/"))
    }

    @Test fun movieDetailsCachedFor24HoursAndHarvestsOtherPosters() = runBlocking {
        serveFixtures()
        val a = api()
        a.movieDetails(hyd, "et00526528")
        a.movieDetails(hyd, "ET00526528")
        assertEquals(1, hits.count { it.startsWith("/movies/hyderabad/x/") })
        // posters of other movies on the page now fill the listing
        serve("/explore/movies-hyderabad", """<script type="application/ld+json">{"@type":"ItemList","itemListElement":[
            {"@type":"ListItem","url":"https://in.bookmyshow.com/hyderabad/movies/oo-torture-prema/ET00526583","name":"Oo Torture Prema"},
            {"@type":"ListItem","url":"https://in.bookmyshow.com/hyderabad/movies/other/ET00000001","name":"Other"}]}</script>""")
        val movies = a.listings(hyd)!!.nowShowing
        assertTrue(movies[0].posterUrl!!.contains("oo-torture-prema-et00526583"))
        assertNull(movies[1].posterUrl)
        now += 24 * 60 * 60 * 1000L + 1
        a.movieDetails(hyd, "ET00526528")
        assertEquals(2, hits.count { it.startsWith("/movies/hyderabad/x/") })
    }

    @Test fun posterUrlIsAnsweredFromAPageThatListedItAndFetchesOnlyWhenUnknown() = runBlocking {
        serveFixtures()
        val a = api()
        a.movieDetails(hyd, "ET00526528")
        val before = hits.count { it.startsWith("/movies/hyderabad/x/") }
        assertTrue(a.posterUrl(hyd, "et00526583")!!.contains("oo-torture-prema-et00526583"))
        assertEquals("a poster the first page listed needs no page of its own", before, hits.count { it.startsWith("/movies/hyderabad/x/") })
        a.posterUrl(hyd, "ET00526528")
        assertEquals(before, hits.count { it.startsWith("/movies/hyderabad/x/") })
        serve("/movies/hyderabad/x/ET00000001", "<html>ET00000001 https://assets-in.bmscdn.com/iedb/movies/images/mobile/thumbnail/xlarge/film-et00000001-123.jpg</html>")
        assertTrue(a.posterUrl(hyd, "et00000001")!!.contains("film-et00000001"))
        assertEquals("a movie no page listed fetches its own page", before + 1, hits.count { it.startsWith("/movies/hyderabad/x/") })
    }

    @Test fun movieDetailsDiskCacheSurvivesNewInstance() = runBlocking {
        serveFixtures()
        val dir = tmp.newFolder()
        val first = api(dir).movieDetails(hyd, "ET00526528")
        assertEquals(first, api(dir).movieDetails(hyd, "ET00526528"))
        assertEquals(1, hits.count { it.startsWith("/movies/hyderabad/x/") })
        assertTrue(dir.resolve("ET00526528.json").exists())
    }

    @Test fun cacheEntryWithoutLandscapeRefetches() = runBlocking {
        serveFixtures()
        val dir = tmp.newFolder()
        // An entry saved before landscape art existed: no "landscapeUrl" key.
        dir.resolve("ET00526528.json").writeText("""{"fetchedAt":$now,"posterUrl":"https://x/p.jpg","releaseDate":"2026-12-11","full":true}""")
        val d = api(dir).movieDetails(hyd, "ET00526528")
        assertEquals(1, hits.count { it.startsWith("/movies/hyderabad/x/") })
        assertTrue(d.landscapeUrl!!.contains("et00526528-dbmnwbwjfc-landscape"))
        api(dir).movieDetails(hyd, "ET00526528")
        assertEquals("refetched once, then cached", 1, hits.count { it.startsWith("/movies/hyderabad/x/") })
    }

    @Test fun pageWithoutLandscapeIsCachedFullAndNotRefetched() = runBlocking {
        serve("/movies/hyderabad/x/ET00000001", "<html>ET00000001 https://assets-in.bmscdn.com/iedb/movies/images/mobile/thumbnail/xlarge/film-et00000001-123.jpg</html>")
        val dir = tmp.newFolder()
        val d = api(dir).movieDetails(hyd, "ET00000001")
        assertNull(d.landscapeUrl)
        assertEquals(d, api(dir).movieDetails(hyd, "ET00000001"))
        assertEquals(1, hits.count { it.startsWith("/movies/hyderabad/x/") })
    }

    @Test fun releaseDateFormats() {
        assertEquals(LocalDate.of(2026, 12, 11), MoviePageParser.parseDate("2026-12-11T00:00:00"))
        assertEquals(LocalDate.of(2026, 12, 11), MoviePageParser.parseDate("Dec 11, 2026"))
        assertEquals(LocalDate.of(2026, 12, 11), MoviePageParser.parseDate("11 Dec, 2026"))
        assertEquals(LocalDate.of(2026, 12, 11), MoviePageParser.parseDate("2026-12-11"))
        assertNull(MoviePageParser.parseDate("soon"))
    }

    private fun ld(json: String) = """<script type="application/ld+json">$json</script>"""
    private val other = ld("""{"@type":"Movie","url":"https://in.bookmyshow.com/hyderabad/movies/other/ET00000002","releasedEvent":{"startDate":"2027-05-05"}}""") +
        """<script>{"releaseDate":"Jan 1, 2027","startDate":"2027-02-02"}</script>"""

    @Test fun releaseDateIgnoresOtherMovies() {
        val target = ld("""{"@type":"Movie","url":"https://in.bookmyshow.com/hyderabad/movies/t/ET00000001","releasedEvent":{"startDate":"2026-12-11"}}""")
        val page = "ET00000001 $other $target"
        assertEquals(LocalDate.of(2026, 12, 11), MoviePageParser.parse(page, "ET00000001").details.releaseDate)
    }

    @Test fun releaseDateNullWhenOnlyOtherMoviesHaveDates() {
        val page = "ET00000001 $other " + ld("""{"@type":"Movie","url":"https://in.bookmyshow.com/hyderabad/movies/t/ET00000001"}""")
        assertNull(MoviePageParser.parse(page, "ET00000001").details.releaseDate)
    }

    @Test fun listingsFromExplorePages() = runBlocking {
        serveFixtures()
        val l = api().listings(hyd)!!
        assertTrue(l.nowShowing.any { it.eventCode == "ET00439706" && it.title == "Avengers: Doomsday" })
        assertTrue(l.nowShowing.any { it.eventCode == "ET00526528" })
        assertTrue(l.comingSoon.any { it.eventCode == "ET00526502" && it.title == "Ruby" })
        assertTrue(l.nowShowing.all { it.posterUrl == null && it.eventGroup == null })
    }

    @Test fun listingsFreshHitDoesNoNetwork() = runBlocking {
        serveFixtures()
        val a = api()
        val first = a.listings(hyd)!!
        assertEquals(2, exploreHits())
        now += LISTINGS_FRESH_MS - 1
        assertEquals(first, a.listings(hyd))
        assertEquals(2, exploreHits())
    }

    @Test fun listingsSurviveANewInstanceThroughTheDiskCache() = runBlocking {
        serveFixtures()
        val dir = tmp.newFolder()
        val first = api(dir).listings(hyd)!!
        assertEquals(first, api(dir).listings(hyd))
        assertEquals(2, exploreHits())
        assertTrue(dir.resolve("listings-hyderabad.json").exists())
    }

    @Test fun listingsRefetchedOnceTheTtlPasses() = runBlocking {
        serveFixtures()
        val a = api()
        a.listings(hyd)
        now += LISTINGS_FRESH_MS
        a.listings(hyd)
        assertEquals(4, exploreHits())
    }

    @Test fun staleListingsAreServedAtOnceAndRefreshedInTheBackground() = runBlocking {
        serveFixtures()
        val scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Default)
        val a = api(refreshScope = scope)
        val first = a.listings(hyd)!!
        now += LISTINGS_FRESH_MS + 1
        serve("/explore/movies-hyderabad", """<script type="application/ld+json">{"@type":"ItemList","itemListElement":[
            {"@type":"ListItem","url":"https://in.bookmyshow.com/hyderabad/movies/new/ET00000009","name":"New"}]}</script>""")
        assertEquals("the old list comes back immediately", first, a.listings(hyd))
        val deadline = System.currentTimeMillis() + 5_000
        while (a.listings(hyd)!!.nowShowing.map { it.eventCode } != listOf("ET00000009") && System.currentTimeMillis() < deadline) Thread.sleep(20)
        assertEquals(listOf("ET00000009"), a.listings(hyd)!!.nowShowing.map { it.eventCode })
        assertEquals("one refresh of both pages", 4, exploreHits())
        scope.coroutineContext[kotlinx.coroutines.Job]!!.cancel()
    }

    @Test fun listingsOlderThanTheBackgroundBandAreFetchedInTheForeground() = runBlocking {
        serveFixtures()
        val scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Default)
        val a = api(refreshScope = scope)
        a.listings(hyd)
        now += LISTINGS_BACKGROUND_MAX_MS + 1
        serve("/explore/movies-hyderabad", """<script type="application/ld+json">{"@type":"ItemList","itemListElement":[
            {"@type":"ListItem","url":"https://in.bookmyshow.com/hyderabad/movies/new/ET00000009","name":"New"}]}</script>""")
        assertEquals("the new list comes back at once, not the old one", listOf("ET00000009"), a.listings(hyd)!!.nowShowing.map { it.eventCode })
        assertEquals(4, exploreHits())
        scope.coroutineContext[kotlinx.coroutines.Job]!!.cancel()
    }

    @Test fun listingsOlderThanTheBackgroundBandFallBackToTheOldCopyWhenTheFetchFails() = runBlocking {
        serveFixtures()
        val scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Default)
        val a = api(refreshScope = scope)
        val first = a.listings(hyd)!!
        now += LISTINGS_BACKGROUND_MAX_MS + 1
        serve("/explore/movies-hyderabad", "", 500)
        serve("/explore/upcoming-movies-hyderabad", "", 500)
        assertEquals(first, a.listings(hyd))
        assertEquals("the fetch was tried first", 4, exploreHits())
        scope.coroutineContext[kotlinx.coroutines.Job]!!.cancel()
    }

    @Test fun aListingJustInsideTheBackgroundBandIsServedWithoutWaitingForTheFetch() = runBlocking {
        serveFixtures()
        val scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Default)
        val a = api(refreshScope = scope)
        val first = a.listings(hyd)!!
        now += LISTINGS_BACKGROUND_MAX_MS - 1
        serve("/explore/movies-hyderabad", """<script type="application/ld+json">{"@type":"ItemList","itemListElement":[
            {"@type":"ListItem","url":"https://in.bookmyshow.com/hyderabad/movies/new/ET00000009","name":"New"}]}</script>""")
        assertEquals("the old list comes back immediately", first, a.listings(hyd))
        scope.coroutineContext[kotlinx.coroutines.Job]!!.cancel()
    }

    @Test fun staleListingsStandInWhenTheRefreshFails() = runBlocking {
        serveFixtures()
        val a = api()
        val first = a.listings(hyd)!!
        now += LISTINGS_FRESH_MS + 1
        serve("/explore/movies-hyderabad", "", 500)
        serve("/explore/upcoming-movies-hyderabad", "", 500)
        assertEquals(first, a.listings(hyd))
    }

    @Test fun listingsOlderThanAWeekAreNotServed() = runBlocking {
        serveFixtures()
        val a = api()
        a.listings(hyd)
        now += LISTINGS_MAX_STALE_MS + 1
        serve("/explore/movies-hyderabad", "", 500)
        serve("/explore/upcoming-movies-hyderabad", "", 500)
        assertNull(a.listings(hyd))
    }

    @Test fun aHalfResultIsNotCached() = runBlocking {
        serveFixtures()
        serve("/explore/upcoming-movies-hyderabad", "", 500)
        val a = api()
        assertTrue(a.listings(hyd)!!.comingSoon.isEmpty())
        serve("/explore/upcoming-movies-hyderabad", fx("upcoming-movies-hyderabad.html"))
        assertTrue(a.listings(hyd)!!.comingSoon.isNotEmpty())
    }

    @Test fun listingsPostersOutliveTheDetailsTtl() = runBlocking {
        serveFixtures()
        val dir = tmp.newFolder()
        val a = api(dir)
        a.movieDetails(hyd, "ET00526528")
        now += 24 * 60 * 60 * 1000L + 1   // the 24 h details entry has expired, the poster URL is still good
        val movie = a.listings(hyd)!!.nowShowing.first { it.eventCode == "ET00526528" }
        assertTrue(movie.posterUrl!!.contains("et00526528"))
        a.movieDetails(hyd, "ET00526528")
        assertEquals("details still refetch after 24 h", 2, hits.count { it.startsWith("/movies/hyderabad/x/") })
    }

    @Test fun aCitySlugThatIsNotAFileNamePartIsKeptInMemoryOnly() = runBlocking {
        serve("/explore/movies-a/b", fx("movies-hyderabad.html"))
        serve("/explore/upcoming-movies-a/b", fx("upcoming-movies-hyderabad.html"))
        val dir = tmp.newFolder()
        val a = api(dir)
        val first = a.listings(City("A", "a/b", "A"))!!
        assertEquals(emptyList<String>(), dir.list()!!.toList())
        assertEquals(first, a.listings(City("A", "a/b", "A")))
        assertEquals(2, exploreHits())
    }

    @Test fun listingsOneFailingPageIsEmptyList() = runBlocking {
        serveFixtures()
        serve("/explore/upcoming-movies-hyderabad", "", 500)
        val l = api().listings(hyd)!!
        assertTrue(l.nowShowing.isNotEmpty()); assertTrue(l.comingSoon.isEmpty())
    }

    private val newNowPage = """<script type="application/ld+json">{"@type":"ItemList","itemListElement":[
        {"@type":"ListItem","url":"https://in.bookmyshow.com/hyderabad/movies/new/ET00000009","name":"New"}]}</script>"""

    @Test fun listingsOneFailingPageKeepsItsSavedCopyAndShowsTheFreshOtherPage() = runBlocking {
        serveFixtures()
        val a = api()
        val first = a.listings(hyd)!!
        now += LISTINGS_BACKGROUND_MAX_MS + 1
        serve("/explore/movies-hyderabad", newNowPage)
        serve("/explore/upcoming-movies-hyderabad", "", 500)
        val l = a.listings(hyd)!!
        assertEquals(listOf("ET00000009"), l.nowShowing.map { it.eventCode })
        assertTrue(first.comingSoon.isNotEmpty())
        assertEquals("the failed page comes from the saved copy", first.comingSoon, l.comingSoon)
    }

    @Test fun aMergedListingStaysStaleSoTheNextCallRefreshesIt() = runBlocking {
        serveFixtures()
        val a = api()
        val first = a.listings(hyd)!!
        now += LISTINGS_BACKGROUND_MAX_MS + 1
        serve("/explore/movies-hyderabad", newNowPage)
        serve("/explore/upcoming-movies-hyderabad", "", 500)
        a.listings(hyd)
        val hitsAfterMerge = exploreHits()
        serveFixtures()
        assertEquals("the failed page is fetched again at once", first, a.listings(hyd))
        assertEquals(hitsAfterMerge + 2, exploreHits())
        a.listings(hyd)
        assertEquals("now both pages are fresh", hitsAfterMerge + 2, exploreHits())
    }

    @Test fun aMergedListingSurvivesBothPagesFailingLater() = runBlocking {
        serveFixtures()
        val a = api()
        a.listings(hyd)
        now += LISTINGS_BACKGROUND_MAX_MS + 1
        serve("/explore/movies-hyderabad", newNowPage)
        serve("/explore/upcoming-movies-hyderabad", "", 500)
        val merged = a.listings(hyd)!!
        serve("/explore/movies-hyderabad", "", 500)
        assertEquals(merged, a.listings(hyd))
    }

    @Test fun aFailedPageWithNoSavedCopyIsNotCachedAsFresh() = runBlocking {
        serveFixtures()
        serve("/explore/upcoming-movies-hyderabad", "", 500)
        val a = api()
        val l = a.listings(hyd)!!
        assertTrue(l.nowShowing.isNotEmpty()); assertTrue(l.comingSoon.isEmpty())
        val before = exploreHits()
        serveFixtures()
        assertTrue(a.listings(hyd)!!.comingSoon.isNotEmpty())
        assertEquals("fetched again, not served from cache", before + 2, exploreHits())
    }

    @Test fun anOldListingFileWithoutPerPageTimesStillLoads() = runBlocking {
        val dir = kotlin.io.path.createTempDirectory().toFile()
        dir.resolve("listings-hyderabad.json").writeText("""{"fetchedAt":$now,"now":[["Old","ET00000001"]],"soon":[["Soon","ET00000002"]]}""")
        val l = api(dir).listings(hyd)!!
        assertEquals(listOf("ET00000001"), l.nowShowing.map { it.eventCode })
        assertEquals(listOf("ET00000002"), l.comingSoon.map { it.eventCode })
        assertEquals(0, exploreHits())
    }

    /** A scope whose job can be swapped, to launch into a cancelled one and then a live one with the same LookupApi. */
    private class SwitchScope(var job: kotlinx.coroutines.Job) : kotlinx.coroutines.CoroutineScope {
        override val coroutineContext get() = job + kotlinx.coroutines.Dispatchers.Default
    }
    private suspend fun kotlinx.coroutines.Job.joinChildren() = children.toList().forEach { it.join() }
    private fun staleApi(refreshScope: kotlinx.coroutines.CoroutineScope, clock: () -> Long = { now }): LookupApi = runBlocking {
        serveFixtures()
        val a = LookupApi(BmsHttp(OkHttpClient(), queue), server.url("/"), null, clock, refreshScope)
        a.listings(hyd)
        now += LISTINGS_FRESH_MS + 1
        a
    }

    @Test fun aFailedBackgroundRefreshDoesNotBlockTheNextOne() = runBlocking {
        val job = kotlinx.coroutines.Job()
        val a = staleApi(SwitchScope(job))
        serve("/explore/movies-hyderabad", "", 500)
        serve("/explore/upcoming-movies-hyderabad", "", 500)
        val base = exploreHits()
        a.listings(hyd); job.joinChildren()
        assertEquals(base + 2, exploreHits())
        a.listings(hyd); job.joinChildren()
        assertEquals("a new refresh started after the failed one", base + 4, exploreHits())
        job.cancel()
    }

    @Test fun aCancelledRefreshScopeDoesNotLeaveTheRefreshFlagSet() = runBlocking {
        val dead = kotlinx.coroutines.Job().also { it.cancel() }
        val live = kotlinx.coroutines.Job()
        val scope = SwitchScope(dead)
        val a = staleApi(scope)
        val base = exploreHits()
        a.listings(hyd)
        assertEquals("nothing ran in the cancelled scope", base, exploreHits())
        scope.job = live
        // the cancelled launch releases the flag asynchronously, so retry until a call gets to start the refresh
        val deadline = System.currentTimeMillis() + 5_000
        while (exploreHits() == base && System.currentTimeMillis() < deadline) { a.listings(hyd); live.joinChildren(); Thread.sleep(10) }
        assertEquals("a later call refreshes", base + 2, exploreHits())
        live.cancel()
    }

    @Test fun anUnexpectedExceptionInTheBackgroundRefreshIsSwallowed() = runBlocking {
        val uncaught = java.util.concurrent.CopyOnWriteArrayList<Throwable>()
        val job = kotlinx.coroutines.Job()
        val scope = kotlinx.coroutines.CoroutineScope(job + kotlinx.coroutines.Dispatchers.Default + kotlinx.coroutines.CoroutineExceptionHandler { _, e -> uncaught += e })
        val testThread = Thread.currentThread()
        var armed = false
        val a = staleApi(scope, clock = { if (armed && Thread.currentThread() != testThread) throw IllegalStateException("boom") else now })
        armed = true
        val base = exploreHits()
        a.listings(hyd); job.joinChildren()
        assertTrue("nothing escaped the refresh: $uncaught", uncaught.isEmpty())
        armed = false
        a.listings(hyd); job.joinChildren()
        assertEquals("the flag was reset, so the next call refreshes", base + 2, exploreHits())
        job.cancel()
    }

    @Test fun twoConcurrentCallsOnAStaleEntryStartOneRefresh() = runBlocking {
        val job = kotlinx.coroutines.Job()
        val a = staleApi(SwitchScope(job))
        val gate = java.util.concurrent.CountDownLatch(1)
        val base = exploreHits()
        for (p in listOf("movies", "upcoming-movies")) {
            val body = fx("$p-hyderabad.html")
            routes["/explore/$p-hyderabad"] = { gate.await(); MockResponse.Builder().code(200).body(body).build() }
        }
        try {
            val calls = (1..2).map { async(kotlinx.coroutines.Dispatchers.Default) { a.listings(hyd) } }
            calls.forEach { it.await() }
        } finally { gate.countDown() }
        job.joinChildren()
        assertEquals("one refresh of both pages", base + 2, exploreHits())
        job.cancel()
    }

    @Test fun listingsAreWrittenThroughAUniqueTempFile() = runBlocking {
        serveFixtures()
        val dir = tmp.newFolder()
        assertTrue(dir.resolve("listings-hyderabad.json.tmp").mkdir()) // a fixed temp name would collide with this
        api(dir).listings(hyd)
        assertTrue(dir.resolve("listings-hyderabad.json").isFile)
        assertEquals("no stray temp file", listOf("listings-hyderabad.json", "listings-hyderabad.json.tmp"), dir.list()!!.filter { it.startsWith("listings-") }.sorted())
    }

    @Test fun listingsNullWhenUnavailable() = runBlocking {
        serve("/explore/movies-hyderabad", "<html>Just a moment</html>")
        serve("/explore/upcoming-movies-hyderabad", "", 403)
        assertNull(api().listings(hyd))
    }

    @Test fun formatHintListsFormat() = runBlocking {
        serveFixtures()
        assertEquals(FormatHint.LISTS_FORMAT, api().theatreFormatHint("ALUC", "dolby  cinema"))
    }

    @Test fun formatHintNeverListedWhenAllOpenDatesChecked() = runBlocking {
        serveFixtures()
        // The server answers every date with the 20261216 body, so only that date has shows; today (20270115) is not open.
        assertEquals(FormatHint.NEVER_LISTED, api().theatreFormatHint("ALUC", "IMAX LASER"))
        assertEquals(9, hits.count { it.contains("byvenue") }) // today + the 8 open dates
    }

    @Test fun formatHintUnknownOnFailure() = runBlocking {
        serveFixtures()
        serve("/api/v3/mobile/showtimes/byvenue", "", 500)
        assertEquals(FormatHint.UNKNOWN, api().theatreFormatHint("ALUC", "IMAX"))
    }

    @Test fun cinemasPageGivesOpenDatesAndEditionFormats() = runBlocking {
        serveFixtures()
        val aluc = api().theatres(hyd).theatres.first { it.code == "ALUC" }
        assertTrue(aluc.openDates.toString(), "20261216" in aluc.openDates)
        assertTrue(aluc.editionFormats.toString(), "DOLBY CINEMA 2D" in aluc.editionFormats)
    }

    @Test fun theatreFormatsUnionAcrossDates() = runBlocking {
        serveFixtures()
        val aluc = api().theatres(hyd).theatres.first { it.code == "ALUC" }
        val formats = api().theatreFormats(aluc)
        assertTrue(formats.toString(), "DOLBY CINEMA" in formats && "LASER 4K ATMOS" in formats)
        assertTrue("MS INFVSN" in formats) // edition formats, 2D/3D removed
        assertFalse("2D" in formats)
    }

    @Test fun theatreFormatsCapsAt10Requests() = runBlocking {
        serveFixtures()
        val dates = (1..15).map { "202612%02d".format(it + 10) }
        api().theatreFormats(Theatre("ALUC", "x", "", dates))
        assertEquals(10, hits.count { it.contains("byvenue") })
    }

    @Test fun theatreFormatsWithoutOpenDatesUsesFirstDayOpenDates() = runBlocking {
        serveFixtures()
        val formats = api().theatreFormats(Theatre("ALUC", "x", ""))
        assertTrue("DOLBY CINEMA" in formats)
        assertTrue(hits.count { it.contains("byvenue") } in 2..10)
    }

    @Test fun theatreFormatsCachedFor24Hours() = runBlocking {
        serveFixtures()
        val t = Theatre("ALUC", "x", "", listOf("20261216"))
        val a = api(tmp.newFolder())
        a.theatreFormats(t); a.theatreFormats(t)
        assertEquals(1, hits.count { it.contains("byvenue") })
        now += 25 * 60 * 60 * 1000L
        a.theatreFormats(t)
        assertEquals(2, hits.count { it.contains("byvenue") })
    }

    @Test fun oldFormatCacheIsIgnored() = runBlocking {
        serveFixtures()
        val dir = tmp.newFolder()
        val old = java.io.File(dir, "venue-ALUC.json")
        old.writeText("""{"fetchedAt":$now,"formats":["SCREEN 1 RAW SCREEN FORMAT"]}""")
        val formats = api(dir).theatreFormats(Theatre("ALUC", "x", "", listOf("20261216")))
        assertTrue("fetched afresh", hits.any { it.contains("byvenue") })
        assertFalse(formats.toString(), "SCREEN 1 RAW SCREEN FORMAT" in formats)
        assertTrue("DOLBY CINEMA" in formats)
        assertFalse("the old-name file is removed once the new one is written", old.exists())
        assertTrue(java.io.File(dir, "venue-formats2-ALUC.json").exists())
    }
}
