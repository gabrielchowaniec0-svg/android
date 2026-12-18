package com.kinetic.launcher.island

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.CalendarContract
import androidx.core.content.ContextCompat
import com.kinetic.launcher.KineticSettings
import com.kinetic.launcher.planes.PlaneData
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Flight day: a flight in your calendar ("Flight to Kraków (LO 4)", "UA 1234 ORD → EWR")
 * becomes a live activity. Hours before: a countdown to departure (with the gate if the
 * event mentions one). 40 minutes before: "Boarding". In the air: how far along the
 * flight is, worked out from the event's times, so it works in airplane mode too (and
 * with altitude when the plane has Wi-Fi).
 */
internal object FlightDayRules {
    data class Flight(
        /** "UA1234" */
        val shown: String,
        /** "UAL1234" (for live position) */
        val callsign: String,
        /** "Chicago", "ORD"… or null when the event doesn't say. */
        val to: String?,
        val gate: String?,
    )

    private val CODE = Regex("""\b([A-Z][A-Z0-9]|[A-Z0-9][A-Z])\s?(\d{1,4})\b""")
    private val TO = Regex("""(?i)\bflight\s+to\s+([\p{L} .'-]+?)(?:\s*[(,·|-]|$)""")
    private val ARROW = Regex("""\b([A-Z]{3})\s*(?:→|->|–|-|to)\s*([A-Z]{3})\b""")
    private val GATE = Regex("""(?i)\bgate\s*:?\s*([A-Z]?\d{1,3}[A-Z]?)\b""")

    /** Finds a flight in an event, or null. Only real airline codes count, so "Room B12" doesn't. */
    fun parse(title: String, location: String?, description: String?, airlines: Map<String, String>): Flight? {
        val all = listOfNotNull(title, location, description).joinToString("\n")
        val code = CODE.findAll(title).plus(CODE.findAll(all)).firstOrNull { it.groupValues[1] in airlines } ?: return null
        val air = code.groupValues[1]
        val num = code.groupValues[2]
        val to = TO.find(title)?.groupValues?.get(1)?.trim()?.takeIf { it.isNotEmpty() }
            ?: ARROW.find(all)?.groupValues?.get(2)
        val gate = GATE.find(all)?.groupValues?.get(1)?.uppercase()
        return Flight(air + num, (airlines[air] ?: air) + num, to, gate)
    }

    enum class Phase { None, Soon, Boarding, InAir, Landed }

    /** Boarding starts 40 minutes before departure; shown from 6 hours before until 45 minutes after landing. */
    fun phase(now: Long, dep: Long, arr: Long?): Phase {
        val land = arr ?: (dep + 3 * 3600_000L)
        return when {
            now < dep - 6 * 3600_000L -> Phase.None
            now < dep - 40 * 60_000L -> Phase.Soon
            now < dep -> Phase.Boarding
            now < land -> Phase.InAir
            now < land + 45 * 60_000L -> Phase.Landed
            else -> Phase.None
        }
    }

    /** 0..1 through the flight. */
    fun progress(now: Long, dep: Long, arr: Long): Float =
        if (arr <= dep) 0f else ((now - dep).toFloat() / (arr - dep)).coerceIn(0f, 1f)
}

object FlightDay {
    private val hidden = HashSet<Long>()
    private var lastLiveCheck = 0L
    private var liveNote: String? = null

    suspend fun loop(app: Context) {
        while (true) {
            if (KineticSettings.current.islandFlightDay &&
                ContextCompat.checkSelfPermission(app, Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED
            ) {
                runCatching { check(app) }
            } else {
                LiveHub.remove("flightday")
            }
            delay(30_000)
        }
    }

    private data class Found(val id: Long, val flight: FlightDayRules.Flight, val dep: Long, val arr: Long?)

    private fun find(app: Context, now: Long): Found? {
        val b = CalendarContract.Instances.CONTENT_URI.buildUpon()
        ContentUris.appendId(b, now - 20 * 3600_000L)
        ContentUris.appendId(b, now + 7 * 3600_000L)
        app.contentResolver.query(
            b.build(),
            arrayOf(
                CalendarContract.Instances.EVENT_ID, CalendarContract.Instances.TITLE, CalendarContract.Instances.BEGIN,
                CalendarContract.Instances.END, CalendarContract.Instances.ALL_DAY, CalendarContract.Instances.EVENT_LOCATION,
                CalendarContract.Instances.DESCRIPTION,
            ),
            null, null, "${CalendarContract.Instances.BEGIN} ASC",
        )?.use { c ->
            while (c.moveToNext()) {
                if (c.getInt(4) == 1) continue
                val dep = c.getLong(2)
                val end = c.getLong(3)
                val id = c.getLong(0) * 31 + dep
                if (id in hidden) continue
                val f = FlightDayRules.parse(c.getString(1) ?: continue, c.getString(5), c.getString(6), com.kinetic.launcher.ui.Assistant.AIRLINE) ?: continue
                // An event's end is the landing time when it looks like a flight's length.
                val arr = end.takeIf { it - dep in 20 * 60_000L..20 * 3600_000L }
                if (FlightDayRules.phase(now, dep, arr) == FlightDayRules.Phase.None) continue
                return Found(id, f, dep, arr)
            }
        }
        return null
    }

    private fun check(app: Context) {
        val now = System.currentTimeMillis()
        val found = find(app, now)
        if (found == null) {
            LiveHub.remove("flightday")
            return
        }
        val (id, f, dep, arr) = found
        val to = f.to?.let { " to $it" }.orEmpty()
        val gate = f.gate?.let { "Gate $it" }
        val boardAt = dep - 40 * 60_000L
        val actions = listOf(
            LiveAction("Map") {
                runCatching {
                    app.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.flightaware.com/live/flight/${f.callsign}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }
            },
            LiveAction("Hide") {
                hidden += id
                LiveHub.remove("flightday")
            },
        )
        val live = when (FlightDayRules.phase(now, dep, arr)) {
            FlightDayRules.Phase.Soon -> Live(
                "flightday", "✈", f.shown + to,
                listOfNotNull("Boarding ${hhmm(boardAt)}", gate, "Departs ${hhmm(dep)}").joinToString(" · "),
                countDownTo = dep, totalMs = 6 * 3600_000L, accent = BLUE, priority = 2, actions = actions,
            )
            FlightDayRules.Phase.Boarding -> Live(
                "flightday", "✈", "Boarding · ${f.shown}$to",
                listOfNotNull(gate, "Departs ${hhmm(dep)}").joinToString(" · "),
                countDownTo = dep, totalMs = 40 * 60_000L, accent = GREEN, priority = 3, actions = actions,
            )
            FlightDayRules.Phase.InAir -> {
                val land = arr ?: (dep + 3 * 3600_000L)
                liveCheck(f, now)
                Live(
                    "flightday", "✈", f.shown + to,
                    listOfNotNull(liveNote, if (arr != null) "Lands ${hhmm(arr)}" else null).joinToString(" · ").ifEmpty { "In the air" },
                    countDownTo = land, totalMs = land - dep,
                    progress = if (arr != null) FlightDayRules.progress(now, dep, arr) else null,
                    accent = BLUE, priority = 2, actions = actions,
                )
            }
            FlightDayRules.Phase.Landed -> Live(
                "flightday", "✈", f.shown + (f.to?.let { " · $it" } ?: ""),
                "Welcome" + (f.to?.let { " to $it" } ?: "") + "!", value = "Landed",
                accent = GREEN, priority = 1, actions = actions.takeLast(1),
            )
            FlightDayRules.Phase.None -> null
        }
        if (live == null) LiveHub.remove("flightday") else LiveHub.put(live)
    }

    /** With Wi-Fi on board, add the plane's real altitude now and then (every 3 minutes). */
    private fun liveCheck(f: FlightDayRules.Flight, now: Long) {
        if (now - lastLiveCheck < 3 * 60_000L) return
        lastLiveCheck = now
        if (!com.kinetic.launcher.Net.online()) {
            liveNote = null
            return
        }
        val p = runCatching { PlaneData.byCallsign(f.callsign) }.getOrNull()
        liveNote = p?.let { "%,d ft".format(it.altitudeFt) }
    }

    private fun hhmm(ms: Long) = SimpleDateFormat("h:mm a", Locale.getDefault()).format(Date(ms))

    private const val BLUE = 0xFF0A84FF.toInt()
    private const val GREEN = 0xFF30D158.toInt()
}
