package com.kinetic.launcher.island

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.os.PowerManager
import android.provider.CalendarContract
import androidx.core.content.ContextCompat
import com.kinetic.launcher.NotificationHub
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.Month
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

/**
 * The rules for pinned countdowns, kept apart so they can be tested on a computer:
 * understanding "christmas", "my trip on march 3", "mom's birthday", and what the
 * island shows ("12 days", "5h 20m", "Today!").
 */
internal object CountdownRules {
    const val MAX = 3

    /** [date] is null when it wasn't said ("mom's birthday"): look in the calendar. [minute] is minutes after midnight. */
    data class Pin(val label: String, val date: LocalDate?, val minute: Int? = null)

    private val HOLIDAYS = mapOf(
        "christmas" to (12 to 25), "christmas day" to (12 to 25), "xmas" to (12 to 25), "christmas eve" to (12 to 24),
        "new year" to (1 to 1), "new years" to (1 to 1), "new year's" to (1 to 1), "new year's day" to (1 to 1), "new years day" to (1 to 1),
        "new year's eve" to (12 to 31), "new years eve" to (12 to 31), "halloween" to (10 to 31),
        "valentine's day" to (2 to 14), "valentines day" to (2 to 14), "4th of july" to (7 to 4), "fourth of july" to (7 to 4),
        "independence day" to (7 to 4), "st patrick's day" to (3 to 17), "st. patrick's day" to (3 to 17),
    )
    private val NAMES = mapOf(
        "xmas" to "Christmas", "christmas day" to "Christmas", "new year" to "New Year's Day", "new years" to "New Year's Day",
        "new year's" to "New Year's Day", "new years day" to "New Year's Day", "new years eve" to "New Year's Eve",
        "valentines day" to "Valentine's Day", "fourth of july" to "4th of July", "st. patrick's day" to "St. Patrick's Day",
    )

    private val TIME = Regex("""\s+at\s+(\d{1,2})(?::(\d{2}))?\s*(am|pm|a\.m\.|p\.m\.)?$""")
    private val MONTH_DAY = Regex("""([a-z]+)\.?\s+(\d{1,2})(?:st|nd|rd|th)?(?:,?\s+(\d{4}))?""")
    private val DAY_MONTH = Regex("""(\d{1,2})(?:st|nd|rd|th)?\s+(?:of\s+)?([a-z]+)(?:,?\s+(\d{4}))?""")
    private val SLASH = Regex("""(\d{1,2})/(\d{1,2})(?:/(\d{2}|\d{4}))?""")
    private val LEAD = Regex("""^(?:my|the|our|a)\s+""")
    private val TAIL = Regex("""\s+(?:on|is on|is|in|at|for)$""")

    fun parse(raw: String, today: LocalDate): Pin? {
        var t = raw.trim().lowercase(Locale.US).trimEnd('.', '!', '?').replace('’', '\'').replace(Regex("\\s+"), " ")
        var minute: Int? = null
        TIME.find(t)?.let { m ->
            var h = m.groupValues[1].toInt()
            val mi = m.groupValues[2].toIntOrNull() ?: 0
            val ap = m.groupValues[3]
            if (h in 0..23 && mi in 0..59) {
                if (ap.startsWith("p") && h < 12) h += 12
                if (ap.startsWith("a") && h == 12) h = 0
                if (ap.isEmpty() && h in 1..6) h += 12 // "at 3" means the afternoon
                minute = h * 60 + mi
                t = t.substring(0, m.range.first).trim()
            }
        }
        t = t.replace(LEAD, "").trim()
        if (t.isEmpty()) return null
        date(t, today)?.let { return Pin(NAMES[t] ?: words(t), it, minute) }
        val w = t.split(' ')
        for (i in 1 until w.size) {
            val d = date(w.drop(i).joinToString(" "), today) ?: continue
            val label = w.take(i).joinToString(" ").replace(TAIL, "").trim(',', ' ').replace(LEAD, "").trim()
            if (label.isEmpty()) continue
            return Pin(cap(label), d, minute)
        }
        return Pin(cap(t), null, minute)
    }

    /** A date in some text ("Mom's birthday is December 20"), or null. */
    fun dateIn(text: String, today: LocalDate): LocalDate? {
        val t = text.lowercase(Locale.US)
        for (re in listOf(MONTH_DAY, DAY_MONTH, SLASH)) {
            re.findAll(t).forEach { m -> date(m.value, today)?.let { return it } }
        }
        return null
    }

    /** The next time this date comes round ("march 3", "3/3", "christmas", "friday"), or null. */
    fun date(t: String, today: LocalDate): LocalDate? {
        fun next(m: Int, d: Int, year: String?): LocalDate? {
            val y = year?.takeIf { it.isNotEmpty() }?.toInt()?.let { if (it < 100) 2000 + it else it }
            val x = runCatching { LocalDate.of(y ?: today.year, m, d) }.getOrNull() ?: return null
            return when {
                !x.isBefore(today) -> x
                y == null -> runCatching { LocalDate.of(today.year + 1, m, d) }.getOrNull()
                else -> null
            }
        }
        HOLIDAYS[t]?.let { (m, d) -> return next(m, d, null) }
        when (t) {
            "today" -> return today
            "tomorrow" -> return today.plusDays(1)
            "thanksgiving" -> {
                fun tg(y: Int): LocalDate {
                    var x = LocalDate.of(y, 11, 1)
                    while (x.dayOfWeek != DayOfWeek.THURSDAY) x = x.plusDays(1)
                    return x.plusWeeks(3)
                }
                return tg(today.year).let { if (it.isBefore(today)) tg(today.year + 1) else it }
            }
        }
        DayOfWeek.values().firstOrNull { it.name.lowercase() == t.removePrefix("next ").removePrefix("this ") }?.let { d ->
            var x = today.plusDays(1)
            while (x.dayOfWeek != d) x = x.plusDays(1)
            return x
        }
        MONTH_DAY.matchEntire(t)?.let { m -> month(m.groupValues[1])?.let { mo -> return next(mo, m.groupValues[2].toInt(), m.groupValues[3]) } }
        DAY_MONTH.matchEntire(t)?.let { m -> month(m.groupValues[2])?.let { mo -> return next(mo, m.groupValues[1].toInt(), m.groupValues[3]) } }
        SLASH.matchEntire(t)?.let { m ->
            val mo = m.groupValues[1].toInt()
            if (mo in 1..12) return next(mo, m.groupValues[2].toInt(), m.groupValues[3])
        }
        return null
    }

    private fun month(word: String): Int? =
        if (word.length < 3) null else Month.values().firstOrNull { it.name.lowercase().startsWith(word) }?.value

    private fun cap(s: String) = s.replaceFirstChar { it.uppercase() }

    private fun words(s: String) = s.split(' ').joinToString(" ") { w -> if (w == "of") w else cap(w) }

    /** What the island shows: "12 days", "1 day", "5h 20m", "12 min", "Today!". */
    fun value(nowMs: Long, atMs: Long, zone: ZoneId): String {
        val left = atMs - nowMs
        if (left <= 0) return "Today!"
        if (left < 3600_000L) return "${(left + 59_999) / 60_000} min"
        if (left < 24 * 3600_000L) {
            val m = (left + 59_999) / 60_000
            return "${m / 60}h ${m % 60}m"
        }
        val days = ChronoUnit.DAYS.between(day(nowMs, zone), day(atMs, zone)).coerceAtLeast(1)
        return if (days == 1L) "1 day" else "$days days"
    }

    /** Gone the day after it happened. */
    fun expired(nowMs: Long, atMs: Long, zone: ZoneId): Boolean = day(nowMs, zone).isAfter(day(atMs, zone))

    fun day(ms: Long, zone: ZoneId): LocalDate = Instant.ofEpochMilli(ms).atZone(zone).toLocalDate()

    fun at(date: LocalDate, minute: Int?, zone: ZoneId): Long =
        date.atStartOfDay(zone).toInstant().toEpochMilli() + (minute ?: 0) * 60_000L

    /** Which one "remove countdown xmas" means: by name, or the newest when no name is given. */
    fun <T> pick(items: List<T>, label: (T) -> String, query: String?): T? {
        if (query.isNullOrBlank()) return items.lastOrNull()
        val q = query.lowercase(Locale.US).replace(LEAD, "").trim()
        val alias = NAMES[q]?.lowercase(Locale.US)
        return items.firstOrNull { label(it).lowercase(Locale.US) == q || label(it).lowercase(Locale.US) == alias }
            ?: items.firstOrNull { label(it).lowercase(Locale.US).contains(q) || q.contains(label(it).lowercase(Locale.US)) }
    }
}

/**
 * Pinned countdowns ("countdown to christmas"): up to three, kept on the phone. The
 * soonest one shows in the island when nothing else is going on (days left, then
 * hours and minutes on the last day), with confetti when it arrives. It goes away
 * by itself the day after.
 */
object Countdowns {
    data class Pinned(val id: Long, val label: String, val at: Long, val celebrated: Boolean = false)

    private const val KEY = "countdowns"
    private const val ID = "countdown"
    private const val PURPLE = 0xFFBF5AF2.toInt()

    private val _all = MutableStateFlow<List<Pinned>>(emptyList())
    /** Soonest first. */
    val all: StateFlow<List<Pinned>> = _all.asStateFlow()
    private var loaded = false

    private fun prefs(c: Context) = com.kinetic.launcher.KineticApp.pen(c)

    fun load(c: Context): List<Pinned> = synchronized(this) {
        if (!loaded) {
            loaded = true
            _all.value = runCatching {
                val arr = JSONArray(prefs(c).getString(KEY, null) ?: "[]")
                (0 until arr.length()).map { i ->
                    arr.getJSONObject(i).let { Pinned(it.getLong("id"), it.getString("label"), it.getLong("at"), it.optBoolean("party")) }
                }
            }.getOrDefault(emptyList()).sortedBy { it.at }
        }
        _all.value
    }

    /** The saved countdowns were replaced (moving in from Kinetic): read them again. */
    fun reload(c: Context) {
        synchronized(this) { loaded = false }
        load(c)
    }

    private fun save(c: Context, list: List<Pinned>) = synchronized(this) {
        val arr = JSONArray()
        list.forEach { arr.put(JSONObject().put("id", it.id).put("label", it.label).put("at", it.at).put("party", it.celebrated)) }
        prefs(c).edit().putString(KEY, arr.toString()).apply()
        _all.value = list.sortedBy { it.at }
        loaded = true
    }

    /** False when three are pinned already. Pinning the same name again moves it to the new date. */
    fun add(c: Context, label: String, at: Long): Boolean {
        val rest = load(c).filter { !it.label.equals(label, ignoreCase = true) }
        if (rest.size >= CountdownRules.MAX) return false
        save(c, rest + Pinned(System.currentTimeMillis(), label, at))
        refresh(c)
        return true
    }

    fun remove(c: Context, id: Long) {
        save(c, load(c).filter { it.id != id })
        refresh(c)
    }

    fun clear(c: Context) {
        save(c, emptyList())
        refresh(c)
    }

    /** Finds "mom's birthday" or "my trip" in your calendar (the next year), or in things you asked Kinetic to remember. */
    fun lookUp(c: Context, label: String): Pair<Long, Boolean>? {
        val zone = ZoneId.systemDefault()
        val q = label.lowercase(Locale.US)
        if (ContextCompat.checkSelfPermission(c, Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED) {
            val now = System.currentTimeMillis()
            val b = CalendarContract.Instances.CONTENT_URI.buildUpon()
            ContentUris.appendId(b, now)
            ContentUris.appendId(b, now + 400L * 24 * 3600_000L)
            runCatching {
                c.contentResolver.query(
                    b.build(),
                    arrayOf(CalendarContract.Instances.TITLE, CalendarContract.Instances.BEGIN, CalendarContract.Instances.ALL_DAY),
                    null, null, "${CalendarContract.Instances.BEGIN} ASC",
                )?.use { cur ->
                    while (cur.moveToNext()) {
                        val title = (cur.getString(0) ?: continue).lowercase(Locale.US)
                        if (!title.contains(q)) continue
                        val begin = cur.getLong(1)
                        // All-day events are stored in UTC: count to the start of that day here.
                        return if (cur.getInt(2) == 1) {
                            CountdownRules.at(Instant.ofEpochMilli(begin).atZone(ZoneId.of("UTC")).toLocalDate(), null, zone) to true
                        } else {
                            begin to true
                        }
                    }
                }
            }
        }
        val mem = com.kinetic.launcher.ui.Memory.find(c, q) ?: return null
        val d = CountdownRules.dateIn(mem.text, LocalDate.now()) ?: return null
        return CountdownRules.at(d, null, zone) to false
    }

    suspend fun loop(app: Context) {
        val power = app.getSystemService(PowerManager::class.java)
        load(app)
        while (true) {
            runCatching { tick(app, power?.isInteractive != false) }
            delay(30_000)
        }
    }

    fun refresh(c: Context) {
        runCatching { tick(c.applicationContext, true, celebrate = false) }
    }

    private fun tick(app: Context, screenOn: Boolean, celebrate: Boolean = true) {
        val zone = ZoneId.systemDefault()
        val now = System.currentTimeMillis()
        var list = load(app)
        val fresh = list.filter { !CountdownRules.expired(now, it.at, zone) }
        if (fresh.size != list.size) save(app, fresh)
        list = fresh
        // Confetti when one arrives (once; tried again later if the island was hidden).
        if (celebrate && screenOn) {
            list.firstOrNull { now >= it.at && !it.celebrated }?.let { p ->
                if (IslandBus.celebrate("🎉", "${p.label} is here!")) {
                    list = list.map { if (it.id == p.id) it.copy(celebrated = true) else it }
                    save(app, list)
                }
            }
        }
        val first = list.firstOrNull()
        if (first == null) {
            LiveHub.remove(ID)
            return
        }
        // Stays out of the way of music, timers, calls and other live things, except in its last hour.
        val busy = LiveHub.lives.value.any { it.id != ID } || NotificationHub.trip.value != null || NotificationHub.timer.value != null ||
            NotificationHub.nav.value != null || NotificationHub.score.value != null || NotificationHub.playingPackage.value != null ||
            TorchLive.state.value != null
        val left = first.at - now
        if (busy && left !in 1 until 3600_000L) {
            LiveHub.remove(ID)
            return
        }
        val arrived = left <= 0
        val whenText = CountdownRules.day(first.at, zone).format(DateTimeFormatter.ofPattern("EEEE, MMMM d", Locale.getDefault())) +
            (if (first.at != CountdownRules.at(CountdownRules.day(first.at, zone), null, zone)) " · " + DateTimeFormatter.ofPattern("h:mm a", Locale.getDefault()).format(Instant.ofEpochMilli(first.at).atZone(zone)) else "")
        val also = list.drop(1).joinToString(" · ") { "${it.label} ${CountdownRules.value(now, it.at, zone)}" }
        LiveHub.put(
            Live(
                ID, if (arrived) "🎉" else "⏳", first.label,
                listOf(if (arrived) "It's here!" else whenText, also).filter { it.isNotBlank() }.joinToString(" · "),
                value = CountdownRules.value(now, first.at, zone),
                accent = PURPLE,
                priority = -1,
                actions = listOf(LiveAction("Remove") { remove(app, first.id) }),
            ),
        )
    }
}
