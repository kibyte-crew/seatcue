package app.seatcue.core.bms

import app.seatcue.core.model.FatalBmsException
import app.seatcue.core.model.Seat
import app.seatcue.core.model.SeatLayout
import app.seatcue.core.model.SeatRow
import app.seatcue.core.model.TransientBmsException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

const val BMS_URL = "https://services-in.bookmyshow.com/doTrans.aspx"

/** Exact form body of the GETSEATLAYOUT request (seatRequestBody in seatlayout.js). */
fun formBody(venueCode: String, sessionId: String): String =
    "strCommand=GETSEATLAYOUT&strAppCode=WEB&strVenueCode=" + venueCode +
        "&lngTransactionIdentifier=0&strParam1=" + sessionId +
        "&strParam2=WEB&strParam3=&strParam4=&strParam5=Y&strParam6=&strParam7=&strParam8=&strParam9=&strParam10=&strFormat=json"

object SeatLayoutCodec {
    private val KEY = "kYp3s6v9y\$B&E)H+MbQeThWmZq4t7w!z".toByteArray(Charsets.UTF_8)
    private val IV = ByteArray(16)
    private val SEAT = Regex("^([A-Za-z])(\\d)(\\d*)(?:\\+(\\d+))?$")

    fun decrypt(base64: String): String {
        val decrypted = try {
            val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
            cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(KEY, "AES"), IvParameterSpec(IV))
            String(cipher.doFinal(Base64.getDecoder().decode(base64)), Charsets.UTF_8)
        } catch (e: Exception) {
            throw FatalBmsException("decrypt failed: ${e.message}")
        }
        if (decrypted.isEmpty()) throw FatalBmsException("decrypt returned empty data")
        return decrypted
    }

    fun parse(decrypted: String): SeatLayout {
        val sections = decrypted.split("||")
        if (sections.size < 2) throw FatalBmsException("decrypted data has no \"||\" separator between legend and rows")
        return SeatLayout(
            categoryNames = parseCategoryNames(sections[0]),
            rows = parseRows(sections[1]),
        )
    }

    private fun parseCategoryNames(legend: String): Map<String, String> {
        val names = LinkedHashMap<String, String>()
        for (entry in legend.split("|")) {
            val fields = entry.split(":")
            if (fields.size < 2) throw FatalBmsException("malformed legend entry \"$entry\"")
            names[fields[1]] = fields[0]
        }
        return names
    }

    /**
     * Spacer rows (empty row code and name, only gaps; PVR/INOX layouts) are dropped and flag the next real row
     * with [SeatRow.spacerBefore].
     */
    private fun parseRows(rows: String): List<SeatRow> {
        val result = ArrayList<SeatRow>()
        var spacer = false
        for (block in rows.split("|").filter { it.isNotEmpty() }) {
            val row = parseRow(block)
            if (row.name.isEmpty()) {
                if (row.seats.any { !it.isGap }) throw FatalBmsException("row without a name has seats: \"$block\"")
                spacer = true
                continue
            }
            result += if (spacer) row.copy(spacerBefore = true) else row
            spacer = false
        }
        return result
    }

    /**
     * Seat tokens, `<category letter><status digit>` followed by:
     * - classic `+`: `A201+22` = 2-digit slot, then `+` and the seat number (slot is the stated one);
     * - PVR/INOX: `B101` = seat number only (slot = token position + 1; `A000` / `A00` are gaps, number 0);
     * - zone: `A1013+1` / `A10110+7` = 2-digit zone plus area-local column, `+`, seat number; gaps are `A0+0`.
     *   The area-local column restarts per area, so slot = token position + 1 (the physical column).
     */
    private fun parseRow(block: String): SeatRow {
        val fields = block.split(":")
        if (fields.size < 3) throw FatalBmsException("malformed row \"$block\"")
        val name = fields[1]
        val seats = fields.drop(2).mapIndexed { column, f ->
            val m = SEAT.matchEntire(f) ?: throw FatalBmsException("malformed seat \"$f\" in row \"$name\"")
            val (letter, status, third, fourth) = m.destructured
            if (fourth.isEmpty() && third.isEmpty()) throw FatalBmsException("malformed seat \"$f\" in row \"$name\"")
            val slotN = if (fourth.isNotEmpty() && third.length == 2) third.toIntOrNull() else column + 1
            val numberN = (if (fourth.isEmpty()) third else fourth).toIntOrNull()
            if (slotN == null || numberN == null) throw FatalBmsException("malformed seat \"$f\" in row \"$name\"")
            Seat(name, slotN, numberN, letter, status[0])
        }
        return SeatRow(fields[0], name, seats[0].category, seats)
    }
}

class SeatLayoutApi(private val fetch: suspend (formBody: String) -> String) {
    suspend fun layout(venueCode: String, sessionId: String): SeatLayout {
        val text = fetch(formBody(venueCode, sessionId))
        val root = try {
            Json.parseToJsonElement(text)
        } catch (e: Exception) {
            throw TransientBmsException("response is not JSON")
        }
        val bms = (root as? JsonObject)?.get("BookMyShow") as? JsonObject
            ?: throw TransientBmsException("response has no BookMyShow key")
        if ((bms["blnSuccess"] as? JsonPrimitive)?.contentOrNull == "false") {
            val ex = (bms["strException"] as? JsonPrimitive)?.contentOrNull
            throw TransientBmsException("BookMyShow reported failure: " + (if (ex.isNullOrEmpty()) root.toString() else ex))
        }
        val data = (bms["strData"] as? JsonPrimitive)?.contentOrNull
        if (data.isNullOrEmpty()) throw TransientBmsException("response has no strData")
        return SeatLayoutCodec.parse(SeatLayoutCodec.decrypt(data))
    }
}
