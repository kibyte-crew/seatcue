package app.seatcue.core.bms

import app.seatcue.core.model.FatalBmsException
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
        assertTrue(r[1].isGap); assertEquals("R5", r[2].id); assertEquals(6, r[2].slot)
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
}
