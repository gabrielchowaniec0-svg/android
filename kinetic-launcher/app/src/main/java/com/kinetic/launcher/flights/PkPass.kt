package com.kinetic.launcher.flights

import org.json.JSONObject
import java.time.LocalDate
import java.time.OffsetDateTime

/** Reads the details of a wallet pass (.pkpass) from an airline's app, website or email. */
object PkPass {
    fun parse(json: String, today: LocalDate): List<Flight> {
        val o = JSONObject(json)
        val code = o.optJSONArray("barcodes")?.optJSONObject(0) ?: o.optJSONObject("barcode")
        val data = code?.optString("message").orEmpty()
        val format = when (code?.optString("format")) {
            "PKBarcodeFormatAztec" -> "AZTEC"
            "PKBarcodeFormatPDF417" -> "PDF_417"
            "PKBarcodeFormatQR" -> "QR_CODE"
            "PKBarcodeFormatCode128" -> "CODE_128"
            else -> ""
        }
        val pass = o.optJSONObject("boardingPass") ?: return emptyList()
        // Every field on the front, as (its key and label) to its value.
        val fields = ArrayList<Triple<String, String, String>>()
        for (group in listOf("headerFields", "primaryFields", "secondaryFields", "auxiliaryFields")) {
            val a = pass.optJSONArray(group) ?: continue
            for (i in 0 until a.length()) {
                val f = a.optJSONObject(i) ?: continue
                fields += Triple(group, (f.optString("key") + " " + f.optString("label")).lowercase(), f.optString("value").trim())
            }
        }
        /** The first field about one of [words] whose value makes sense as [read] sees it. */
        fun find(vararg words: String, read: (String) -> String = { it }): String =
            fields.asSequence().filter { (_, k, _) -> words.any { it in k } }.map { read(it.third) }.firstOrNull { it.isNotEmpty() }.orEmpty()
        // Either words ("5:40 PM") or a full date and time with the airport's own offset.
        fun time(vararg words: String): String = find(*words) { v ->
            runCatching { OffsetDateTime.parse(v).toLocalTime().toString().take(5) }.getOrElse { FlightRules.time(v) }
        }
        val relevant = runCatching { OffsetDateTime.parse(o.optString("relevantDate")) }.getOrNull()
        val ends = fields.filter { it.first == "primaryFields" }.map { it.third.uppercase() }.filter { it.matches(Regex("[A-Z]{3}")) }
        val number = FlightRules.splitNumber(find("flight") { v -> FlightRules.splitNumber(v)?.let { it.first + it.second }.orEmpty() })
        val shared = Flight(
            id = 0,
            airline = number?.first.orEmpty(), number = number?.second.orEmpty(),
            from = ends.getOrElse(0) { "" }, to = ends.getOrElse(1) { "" },
            date = relevant?.toLocalDate()?.toString().orEmpty(),
            departs = time("depart"), boards = time("boarding", "boards"), arrives = time("arriv"),
            terminal = find("terminal") { it.short() }, gate = find("gate") { it.short() }, seat = find("seat") { it.short() },
            group = find("group", "zone") { it.removePrefix("Group").trim().short() },
            passenger = find("passenger", "name"),
            codeFormat = if (data.isEmpty()) "" else format, codeData = if (format.isEmpty()) "" else data,
        )
        // The barcode is the surest source for the flight itself; the fields add times and the gate.
        val legs = Bcbp.parse(data, today)
        if (legs.isEmpty()) return listOf(shared)
        return legs.mapIndexed { i, leg ->
            if (i == 0) FlightRules.merge(shared, leg) else leg.copy(codeFormat = shared.codeFormat, codeData = shared.codeData)
        }
    }

    /** A gate or seat is a few characters; anything longer ("See screens") isn't one. */
    private fun String.short() = if (length <= 5 && any(Char::isLetterOrDigit) && !contains("TBD", true)) this else ""
}
