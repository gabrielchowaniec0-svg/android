package com.kinetic.launcher.flights

import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.abs

/**
 * Reads what's inside a boarding pass barcode. Every airline uses the same layout (IATA's
 * "Bar Coded Boarding Pass"): fixed-width text with the name, booking code, airports,
 * flight, day of the year and seat. It has no times or gate; those aren't in the barcode.
 */
object Bcbp {
    /** One flight per leg (a connection can share one barcode), or empty if this isn't a boarding pass. */
    fun parse(raw: String, today: LocalDate): List<Flight> {
        if (raw.length < 60 || raw[0] != 'M') return emptyList()
        val legs = raw[1].digitToIntOrNull()?.takeIf { it in 1..4 } ?: return emptyList()
        val name = name(raw.substring(2, 22))
        val out = ArrayList<Flight>()
        var at = 23
        repeat(legs) {
            if (at + 37 > raw.length) return out
            val leg = raw.substring(at, at + 37)
            val from = leg.substring(7, 10)
            val to = leg.substring(10, 13)
            val airline = leg.substring(13, 16).trim()
            val number = leg.substring(16, 21).trim().trimStart('0')
            val day = leg.substring(21, 24).trim().toIntOrNull()
            if (!from.all(Char::isLetter) || !to.all(Char::isLetter) || airline.isEmpty()) return out
            out += Flight(
                id = 0,
                airline = airline,
                number = number,
                from = from,
                to = to,
                date = day?.let { date(it, today) }?.toString().orEmpty(),
                seat = leg.substring(25, 29).trim().trimStart('0'),
                passenger = name,
                booking = leg.substring(0, 7).trim(),
                sequence = leg.substring(29, 34).trim().trimStart('0'),
            )
            at += 37 + (leg.substring(35, 37).toIntOrNull(16) ?: return out)
        }
        return out
    }

    /** The barcode only says "day 362", not the year: take the closest one. */
    internal fun date(dayOfYear: Int, today: LocalDate): LocalDate? =
        (-1L..1L).mapNotNull { y -> runCatching { LocalDate.ofYearDay((today.year + y).toInt(), dayOfYear) }.getOrNull() }
            .minByOrNull { abs(ChronoUnit.DAYS.between(today, it)) }

    /** "SMITH/ANNA MS" → "Anna Smith". */
    internal fun name(raw: String): String {
        val parts = raw.trim().split('/', limit = 2)
        val first = parts.getOrElse(1) { "" }.trim().split(' ').filter { it.isNotEmpty() && it !in TITLES }.joinToString(" ")
        return "$first ${parts[0].trim()}".trim().lowercase().replace(Regex("(^|[ '-])(\\p{L})")) { it.groupValues[1] + it.groupValues[2].uppercase() }
    }

    private val TITLES = setOf("MR", "MRS", "MS", "MISS", "MSTR", "DR", "CHD", "INF")
}
