package app.seatcue.core.bms

import app.seatcue.core.model.FatalBmsException
import app.seatcue.core.model.Seat
import app.seatcue.core.model.SeatLayout
import app.seatcue.core.model.SeatRow
import app.seatcue.core.model.SoldOutBmsException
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
        val categoryNames = parseCategoryNames(sections[0])
        return SeatLayout(categoryNames = categoryNames, rows = uniqueSeatIds(uniqueRowNames(parseRows(sections[1]), categoryNames), categoryNames))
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
     * Halls that restart row letters per class would give colliding seat ids and row lookups. A row whose name repeats becomes
     * "<Area> · <letter>" (then " 2", " 3" for a letter repeated within one area); [SeatRow.label] keeps the letter.
     */
    private fun uniqueRowNames(rows: List<SeatRow>, categoryNames: Map<String, String>): List<SeatRow> {
        val repeated = rows.groupingBy { it.name }.eachCount().filterValues { it > 1 }.keys
        if (repeated.isEmpty()) return rows
        val used = HashMap<String, Int>()
        return rows.map { row ->
            if (row.name !in repeated) return@map row
            val base = titleCaseArea(categoryNames[row.category] ?: row.category) + " · " + row.name
            val n = used.merge(base, 1, Int::plus)!!
            val name = if (n == 1) base else "$base $n"
            row.copy(name = name, label = row.name, seats = row.seats.map { it.copy(row = name) })
        }
    }

    /**
     * One physical row may mix two classes whose seat numbers overlap. Seat identity there is class + number: a seat whose id an earlier
     * seat of another class already has gets `row = "<its Area> · <row label>"` (then " 2", " 3" if that still repeats). The
     * [SeatRow] keeps its own name, so [Seat.row] is then not always the name of the row holding the seat.
     */
    private fun uniqueSeatIds(rows: List<SeatRow>, categoryNames: Map<String, String>): List<SeatRow> {
        val taken = HashMap<String, String>()   // seat id -> category
        return rows.map { row ->
            var changed = false
            val seats = row.seats.map { seat ->
                if (seat.isGap) return@map seat
                var out = seat
                val owner = taken[seat.id]
                if (owner != null && owner != seat.category) {
                    val base = titleCaseArea(categoryNames[seat.category] ?: seat.category) + " · " + row.label
                    var n = 1
                    do { out = seat.copy(row = if (n == 1) base else "$base $n"); n++ } while (out.id in taken)
                    changed = true
                }
                taken[out.id] = out.category
                out
            }
            if (changed) row.copy(seats = seats) else row
        }
    }

    /**
     * Seat tokens, `<category letter><status digit>` followed by:
     * - classic `+`: `A201+22` = 2-digit slot, then `+` and the seat number;
     * - PVR/INOX: `B101` = seat number only (slot = token position + 1; `A000` / `A00` are gaps, number 0);
     * - zone: `A1013+1` / `A10110+7` = 2-digit zone plus area-local column, `+`, seat number; gaps are `A0+0`.
     *
     * [Seat.slot] is always the token position + 1 (the drawn column); the token's own slot digits are ignored because halls
     * encode them inconsistently (some count gap tokens, some do not, the zone column restarts per area).
     */
    private fun parseRow(block: String): SeatRow {
        val fields = block.split(":")
        if (fields.size < 3) throw FatalBmsException("malformed row \"$block\"")
        val name = fields[1]
        val seats = fields.drop(2).mapIndexed { column, f ->
            val m = SEAT.matchEntire(f) ?: throw FatalBmsException("malformed seat \"$f\" in row \"$name\"")
            val (letter, status, third, fourth) = m.destructured
            if (fourth.isEmpty() && third.isEmpty()) throw FatalBmsException("malformed seat \"$f\" in row \"$name\"")
            val numberN = (if (fourth.isEmpty()) third else fourth).toIntOrNull()
                ?: throw FatalBmsException("malformed seat \"$f\" in row \"$name\"")
            Seat(name, column + 1, numberN, letter, status[0])
        }
        return SeatRow(fields[0], name, seats[0].category, seats)
    }
}

/** "MAHARAJA CIRCLE" -> "Maharaja Circle": words of 3+ capital letters keep only the first; "BOX A", "First Class" keep the rest as is. */
internal fun titleCaseArea(name: String): String =
    name.split(" ").joinToString(" ") { w ->
        if (w.length >= 3 && w.all { it in 'A'..'Z' }) w[0] + w.substring(1).lowercase() else w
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
            val message = "BookMyShow reported failure: " + (if (ex.isNullOrEmpty()) root.toString() else ex)
            val soldOut = (bms["intExceptionEx"] as? JsonPrimitive)?.contentOrNull == "159" ||
                ex?.contains("sold out", ignoreCase = true) == true
            throw if (soldOut) SoldOutBmsException(message) else TransientBmsException(message)
        }
        val data = (bms["strData"] as? JsonPrimitive)?.contentOrNull
        if (data.isNullOrEmpty()) throw TransientBmsException("response has no strData")
        return SeatLayoutCodec.parse(SeatLayoutCodec.decrypt(data))
    }
}
