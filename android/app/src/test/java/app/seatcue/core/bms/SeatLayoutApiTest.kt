package app.seatcue.core.bms

import app.seatcue.core.model.FatalBmsException
import app.seatcue.core.model.SoldOutBmsException
import app.seatcue.core.model.TransientBmsException
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class SeatLayoutApiTest {
    private fun resource(name: String) =
        javaClass.getResource("/fixtures/$name")!!.readText()

    private fun fixtureCipher() = Json.parseToJsonElement(resource("seatlayout-ALUC-8083.json"))
        .jsonObject["BookMyShow"]!!.jsonObject["strData"]!!.jsonPrimitive.content

    @Test fun parsesLegendAndRows() {
        val l = SeatLayoutCodec.parse("MAJESTIC:A:0000000002:1:N:0|GRAND:B:0000000003:2:N:0||1:R:A101+01:A000+00:A206+05|2:M:B101+01:B406+06")
        assertEquals(mapOf("A" to "MAJESTIC", "B" to "GRAND"), l.categoryNames)
        assertEquals(listOf("R", "M"), l.rows.map { it.name })
        val r = l.rows[0].seats
        assertEquals(listOf(true, false, false), r.map { it.available })
        assertTrue(r[1].isGap); assertEquals("R5", r[2].id); assertEquals(3, r[2].slot)
    }

    @Test fun malformedSeatIsFatal() {
        assertThrows(FatalBmsException::class.java) { SeatLayoutCodec.parse("A:A:0:1:N:0||1:R:XYZ") }
    }

    @Test fun missingSeparatorIsFatal() {
        assertThrows(FatalBmsException::class.java) { SeatLayoutCodec.parse("no separator") }
    }

    @Test fun decryptsCapturedFixture() {
        val expected = resource("seatlayout-ALUC-8083.decrypted.txt")
        assertEquals(expected.trimEnd('\n', '\r'), SeatLayoutCodec.decrypt(fixtureCipher()).trimEnd('\n', '\r'))
    }

    @Test fun parsesDecryptedFixture() {
        val l = SeatLayoutCodec.parse(resource("seatlayout-ALUC-8083.decrypted.txt").trimEnd('\n', '\r'))
        assertTrue(l.rows.isNotEmpty())
    }

    @Test fun emptyDecryptIsFatal() {
        assertThrows(FatalBmsException::class.java) { SeatLayoutCodec.decrypt("") }
    }

    @Test fun formBodyMatchesJs() {
        assertEquals(
            "strCommand=GETSEATLAYOUT&strAppCode=WEB&strVenueCode=ALUC&lngTransactionIdentifier=0&strParam1=8083&strParam2=WEB&strParam3=&strParam4=&strParam5=Y&strParam6=&strParam7=&strParam8=&strParam9=&strParam10=&strFormat=json",
            formBody("ALUC", "8083"),
        )
    }

    @Test fun fetchesAndParsesFixture() = runTest {
        val l = SeatLayoutApi { resource("seatlayout-ALUC-8083.json") }.layout("ALUC", "8083")
        assertTrue(l.rows.isNotEmpty())
    }

    @Test fun blnSuccessFalseIsTransient() = runTest {
        val api = SeatLayoutApi { """{"BookMyShow":{"blnSuccess":"false","strException":"x"}}""" }
        assertThrows(TransientBmsException::class.java) { kotlinx.coroutines.runBlocking { api.layout("V", "1") } }
    }

    @Test fun soldOutResponseIsSoldOutException() = runTest {
        val api = SeatLayoutApi {
            """{"BookMyShow":{"blnSuccess":"false","intException":"3306","strException":"It seems seats are sold out hence we can't proceed further. Please check another show. (#159)","intExceptionEx":"159","strData":""}}"""
        }
        val e = assertThrows(SoldOutBmsException::class.java) { kotlinx.coroutines.runBlocking { api.layout("V", "1") } }
        assertTrue(e is TransientBmsException)
    }

    @Test fun soldOutTextAloneIsEnough() = runTest {
        val api = SeatLayoutApi { """{"BookMyShow":{"blnSuccess":"false","strException":"Seats are SOLD OUT"}}""" }
        assertThrows(SoldOutBmsException::class.java) { kotlinx.coroutines.runBlocking { api.layout("V", "1") } }
    }

    @Test fun nonJsonIsTransient() = runTest {
        val api = SeatLayoutApi { "<html>" }
        assertThrows(TransientBmsException::class.java) { kotlinx.coroutines.runBlocking { api.layout("V", "1") } }
    }

    private fun layoutOf(name: String) = SeatLayoutCodec.parse(resource(name).trimEnd('\n', '\r'))

    @Test fun parsesPvrFormat() {
        val l = layoutOf("seatlayout-PVHM-29308.decrypted.txt")
        assertEquals(listOf("Q", "P", "N", "M", "L", "K", "J", "H", "G", "F", "E", "D", "C", "B", "A"), l.rows.map { it.name })
        assertTrue(l.rows.none { it.name.isEmpty() })
        assertEquals(listOf("P", "J"), l.rows.filter { it.spacerBefore }.map { it.name })
        val q = l.rows[0].seats
        assertEquals("Q1", q.first { !it.isGap }.id)
        assertEquals('1', q.first { !it.isGap }.status)
        assertEquals(26, q.size)
        assertEquals("A", l.rows[0].category)
        assertEquals("B", l.rows[1].category)
    }

    @Test fun parsesInoxFormat() {
        val l = layoutOf("seatlayout-IGMH-90587.decrypted.txt")
        assertEquals(19, l.rows.size)
        assertTrue(l.rows.none { it.name.isEmpty() })
        assertEquals(listOf("B", "K"), l.rows.filter { it.spacerBefore }.map { it.name })
        assertTrue(l.rows.flatMap { it.seats }.any { it.accessible })
    }

    @Test fun allSpacerRowsDropped() {
        val l = SeatLayoutCodec.parse("A:A:A:1:N:0||R:R:A101:A102|::A000:A000|S:S:A101:A102|::A000:A000")
        assertEquals(listOf("R", "S"), l.rows.map { it.name })
        assertEquals(listOf(false, true), l.rows.map { it.spacerBefore })
    }

    @Test fun emptyNameWithSeatsIsFatal() {
        assertThrows(FatalBmsException::class.java) { SeatLayoutCodec.parse("A:A:A:1:N:0||::A101:A102") }
    }

    @Test fun plusFormatStillParses() {
        val s = SeatLayoutCodec.parse("A:A:A:1:N:0||1:R:A201+22").rows[0].seats[0]
        assertEquals(1, s.slot); assertEquals(22, s.number); assertEquals('2', s.status)
    }

    @Test fun parsesZoneFormat() {
        val l = layoutOf("seatlayout-AMBH-124032.decrypted.txt")
        assertEquals(listOf("A", "B", "C", "D", "E"), l.rows.map { it.name })
        assertEquals(listOf(false, true, true, true, true), l.rows.map { it.spacerBefore })
        assertTrue(l.rows.none { it.name.isEmpty() })
        val a = l.rows[0].seats
        val first = a.first { !it.isGap }
        assertEquals("A1", first.id)
        assertEquals(a.indexOf(first) + 1, first.slot)
        assertEquals('1', first.status)
        assertEquals((1..10).map { "A$it" }, a.filter { !it.isGap }.map { it.id })
    }

    @Test fun zoneFormatSlotIsPhysicalColumn() {
        val l = layoutOf("seatlayout-AMBH-123293.decrypted.txt")
        for (row in l.rows) row.seats.forEachIndexed { i, s -> assertEquals("${row.name}${s.number}", i + 1, s.slot) }
        assertEquals(6, l.rows.first { it.name == "A" }.seats.first { !it.isGap }.slot)
        assertTrue(l.rows.map { it.category }.containsAll(listOf("A", "B", "C")))
        assertEquals(mapOf("A" to "PLATINUM", "B" to "GOLD", "C" to "LOUNGERS"), l.categoryNames)
    }

    @Test fun parsesCinepolisZoneFormat() {
        val l = layoutOf("seatlayout-CPMH-9894.decrypted.txt")
        assertEquals(mapOf("A" to "VIP", "B" to "NORMAL"), l.categoryNames)
        assertTrue(l.rows.flatMap { it.seats }.any { it.available })
    }

    @Test fun zoneGapToken() {
        val seats = SeatLayoutCodec.parse("A:A:A:1:N:0||1:R:A000:A0+0:A1013+1").rows[0].seats
        assertEquals(3, seats.size)
        assertTrue(seats[0].isGap && seats[1].isGap)
        assertEquals(3, seats[2].slot); assertEquals(1, seats[2].number); assertEquals('1', seats[2].status)
    }

    // ---- slot is the token position; row names are unique ----

    @Test fun slotIsTokenPositionInEveryFormat() {
        for (f in listOf("SRMO-27809", "BRKH-12864", "SRCA-3045", "ALUC-8083", "PVHM-29308", "AMBH-123293")) {
            for (row in layoutOf("seatlayout-$f.decrypted.txt").rows)
                row.seats.forEachIndexed { i, s -> assertEquals("$f ${row.name}${s.number}", i + 1, s.slot) }
        }
    }

    @Test fun repeatedRowLettersGetUniqueNames() {
        val l = layoutOf("seatlayout-BRKH-12864.decrypted.txt")
        val ids = l.rows.flatMap { it.seats }.filter { !it.isGap }.map { it.id }
        assertEquals(ids.size, ids.toSet().size)
        assertEquals(l.rows.size, l.rows.map { it.name }.toSet().size)
        val maharaja = l.rows.filter { it.category == "B" }
        assertEquals("Maharaja Circle · A", maharaja.first().name)
        assertEquals(listOf("A", "B", "C", "D", "E", "F", "G", "H", "I", "J", "K", "L", "M", "N", "O", "P", "Q"), maharaja.map { it.label })
        assertTrue(maharaja.all { r -> r.seats.all { it.row == r.name } })
        assertEquals("Maharaja Circle · A1", maharaja.first().seats.first { !it.isGap }.id)
        assertEquals(mapOf("A" to "BOX", "B" to "MAHARAJA CIRCLE", "C" to "DRESS CIRCLE", "D" to "FIRST CLASS"), l.categoryNames.mapValues { it.value })
    }

    @Test fun uniqueRowNamesUnchanged() {
        for (f in listOf("ALUC-8083", "AMBH-123293")) {
            val l = layoutOf("seatlayout-$f.decrypted.txt")
            assertTrue(f, l.rows.all { it.label == it.name })
        }
        val aluc = layoutOf("seatlayout-ALUC-8083.decrypted.txt")
        assertTrue(aluc.rows.first { it.name == "G" }.seats.any { it.id == "G10" })
        assertEquals("A1", layoutOf("seatlayout-AMBH-124032.decrypted.txt").rows[0].seats.first { !it.isGap }.id)
    }

    @Test fun repeatedLettersSameAreaGetOrdinal() {
        val rows = SeatLayoutCodec.parse("X:A:A:1:N:0||1:A:A101|2:A:A101").rows
        assertEquals(listOf("X · A", "X · A 2"), rows.map { it.name })
        assertEquals(listOf("A", "A"), rows.map { it.label })
        assertEquals(listOf("X · A1", "X · A 21"), rows.map { it.seats[0].id })
    }

    @Test fun areaNamesAreTitleCased() {
        assertEquals("Maharaja Circle", titleCaseArea("MAHARAJA CIRCLE"))
        assertEquals("Box A", titleCaseArea("BOX A"))
        assertEquals("First Class", titleCaseArea("First Class"))
    }

    @Test fun mixedCategoryRowGetsUniqueSeatIds() {
        val l = layoutOf("seatlayout-CPHY-82466.decrypted.txt")
        val ids = l.rows.flatMap { it.seats }.filter { !it.isGap }.map { it.id }
        assertEquals(ids.size, ids.toSet().size)
        val first = l.rows[0]
        assertEquals("Box A · A", first.name)
        assertEquals("Box A · A7", first.seats.first { !it.isGap && it.category == "A" && it.number == 7 }.id)
        val b7 = first.seats.first { !it.isGap && it.category == "B" && it.number == 7 }
        assertEquals("Box B · A7", b7.id)
        assertEquals("Box A · A", first.name)   // the row itself keeps its name and label
        assertEquals("A", first.label)
    }
}
