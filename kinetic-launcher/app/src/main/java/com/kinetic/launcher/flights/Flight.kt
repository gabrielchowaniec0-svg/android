package com.kinetic.launcher.flights

import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

/** A saved flight. Dates are "2026-12-28" and times "17:40", local to the departure airport. */
data class Flight(
    val id: Long,
    val airline: String = "",
    val number: String = "",
    val from: String = "",
    val to: String = "",
    val date: String = "",
    val departs: String = "",
    val boards: String = "",
    /** Local time where it lands. */
    val arrives: String = "",
    val terminal: String = "",
    val gate: String = "",
    val seat: String = "",
    val group: String = "",
    val passenger: String = "",
    val booking: String = "",
    val sequence: String = "",
    val notes: String = "",
    /** The barcode's type ("AZTEC", "PDF_417", "QR_CODE"…) and exactly what's in it. */
    val codeFormat: String = "",
    val codeData: String = "",
    /** File name of the original picture, if there is one. */
    val picture: String = "",
) {
    val hasCode get() = codeFormat.isNotEmpty() && codeData.isNotEmpty()
    val hasPass get() = hasCode || picture.isNotEmpty()

    /** "UA1234" */
    val shown get() = (airline + number).ifEmpty { "Flight" }
}

/** Everything about flights that doesn't need Android, so it can be tested. */
object FlightRules {
    private val CLOCK = DateTimeFormatter.ofPattern("h:mm a", Locale.US)

    fun day(f: Flight): LocalDate? = runCatching { LocalDate.parse(f.date) }.getOrNull()

    private fun at(f: Flight, time: String, zone: ZoneId): Long? {
        val d = day(f) ?: return null
        val t = runCatching { LocalTime.parse(time) }.getOrNull() ?: return null
        return d.atTime(t).atZone(zone).toInstant().toEpochMilli()
    }

    /** When it leaves, going by the phone's clock (right once you're at the airport). */
    fun departsAt(f: Flight, zone: ZoneId = ZoneId.systemDefault()): Long? = at(f, f.departs, zone)

    /** Boarding time: the one on the pass, or 40 minutes before departure. */
    fun boardsAt(f: Flight, zone: ZoneId = ZoneId.systemDefault()): Long? {
        val dep = departsAt(f, zone)
        val b = at(f, f.boards, zone) ?: return dep?.minus(40 * 60_000L)
        // A flight just after midnight boards the evening before.
        return if (dep != null && b > dep) b - 24 * 3600_000L else b
    }

    /** Over 4 hours after departure, or once its day (and the night after) is over. No date = never. */
    fun isPast(f: Flight, now: Long, zone: ZoneId = ZoneId.systemDefault()): Boolean {
        departsAt(f, zone)?.let { return now > it + 4 * 3600_000L }
        val d = day(f) ?: return false
        return now > d.plusDays(1).atTime(4, 0).atZone(zone).toInstant().toEpochMilli()
    }

    private fun order(f: Flight): String = (f.date.ifEmpty { "9999" }) + " " + f.departs.ifEmpty { "12:00" }

    fun upcoming(all: List<Flight>, now: Long, zone: ZoneId = ZoneId.systemDefault()): List<Flight> =
        all.filter { !isPast(it, now, zone) }.sortedBy(::order)

    fun past(all: List<Flight>, now: Long, zone: ZoneId = ZoneId.systemDefault()): List<Flight> =
        all.filter { isPast(it, now, zone) }.sortedByDescending(::order)

    /** "17:40" → "5:40 PM". */
    fun clock(time: String): String =
        runCatching { LocalTime.parse(time).format(CLOCK) }.getOrDefault("")

    /** "Today", "Tomorrow", "Mon, Dec 28". */
    fun dayWords(f: Flight, today: LocalDate): String {
        val d = day(f) ?: return ""
        return when (ChronoUnit.DAYS.between(today, d)) {
            0L -> "Today"
            1L -> "Tomorrow"
            -1L -> "Yesterday"
            else -> d.format(DateTimeFormatter.ofPattern(if (d.year == today.year) "EEE, MMM d" else "MMM d, yyyy", Locale.US))
        }
    }

    /** "Gate B12 · Seat 12A · Group 2" */
    fun details(f: Flight): String = listOfNotNull(
        f.terminal.ifEmpty { null }?.let { "Terminal $it" },
        f.gate.ifEmpty { null }?.let { "Gate $it" },
        f.seat.ifEmpty { null }?.let { "Seat $it" },
        f.group.ifEmpty { null }?.let { "Group $it" },
    ).joinToString(" · ")

    /** The same flight saved twice (a new boarding pass for a flight you already added). */
    fun same(a: Flight, b: Flight): Boolean =
        a.number.isNotEmpty() && a.airline == b.airline && a.number == b.number && a.date == b.date &&
            (a.passenger.isEmpty() || b.passenger.isEmpty() || a.passenger.equals(b.passenger, true)) &&
            (a.from.isEmpty() || b.from.isEmpty() || a.from == b.from)

    /** [fresh] wins wherever it knows something; everything else (and the id) stays from [old]. */
    fun merge(old: Flight, fresh: Flight): Flight {
        fun p(n: String, o: String) = n.ifEmpty { o }
        return Flight(
            old.id, p(fresh.airline, old.airline), p(fresh.number, old.number), p(fresh.from, old.from), p(fresh.to, old.to),
            p(fresh.date, old.date), p(fresh.departs, old.departs), p(fresh.boards, old.boards), p(fresh.arrives, old.arrives),
            p(fresh.terminal, old.terminal), p(fresh.gate, old.gate), p(fresh.seat, old.seat), p(fresh.group, old.group),
            p(fresh.passenger, old.passenger), p(fresh.booking, old.booking), p(fresh.sequence, old.sequence), p(fresh.notes, old.notes),
            // The barcode's two halves always travel together.
            if (fresh.hasCode) fresh.codeFormat else old.codeFormat,
            if (fresh.hasCode) fresh.codeData else old.codeData,
            p(fresh.picture, old.picture),
        )
    }

    /** "UA 1234", "ua1234" → ("UA", "1234"); null if it isn't a flight number. */
    fun splitNumber(text: String): Pair<String, String>? {
        val t = text.trim().uppercase(Locale.US).replace(" ", "").replace("-", "")
        val m = Regex("([A-Z]{3}|[A-Z][A-Z0-9]|[0-9][A-Z])0*([1-9]\\d{0,3}[A-Z]?)").matchEntire(t) ?: return null
        return m.groupValues[1] to m.groupValues[2]
    }

    /** "5:40 PM", "17:40", "540p" → "17:40"; "" if it isn't a time. */
    fun time(text: String): String {
        val m = Regex("(?i)(?:^|\\D)(\\d{1,2})[:.]?(\\d{2})\\s*([ap])?\\.?m?\\.?(?:\\W|$)").find(text.trim()) ?: return ""
        var h = m.groupValues[1].toInt()
        val min = m.groupValues[2].toInt()
        when (m.groupValues[3].lowercase()) {
            "p" -> if (h < 12) h += 12
            "a" -> if (h == 12) h = 0
        }
        return if (h in 0..23 && min in 0..59) "%02d:%02d".format(Locale.US, h, min) else ""
    }

    fun today(now: Long, zone: ZoneId = ZoneId.systemDefault()): LocalDate = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
}
