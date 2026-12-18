package com.kinetic.launcher.island

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.LocationManager
import android.os.PowerManager
import androidx.core.content.ContextCompat
import com.kinetic.launcher.KineticSettings
import kotlinx.coroutines.delay
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.sqrt

/**
 * The rules for "Rain in minutes", kept apart so they can be tested on a computer.
 * Open-Meteo gives rain in 15-minute steps; each value is the rain that fell in the
 * 15 minutes *before* its time.
 */
internal object RainRules {
    /** Less than this (mm in 15 minutes) counts as dry. */
    const val WET = 0.1
    const val SLOT = 900L

    data class Slot(val endSec: Long, val mm: Double, val snowCm: Double = 0.0)

    enum class Kind { Starts, Stops }

    data class Outlook(
        val kind: Kind,
        /** When it starts or stops (unix seconds). */
        val atSec: Long,
        val snow: Boolean,
        /** The next two hours, 0..1 each (15 minutes a bar). */
        val bars: List<Float>,
        /** "light", "steady" or "heavy": the most it does in the next hour. */
        val strength: String,
    )

    /**
     * Rain (or snow) that starts within the next hour, or that is falling now and stops
     * within the hour. Null when it's dry for the next hour, or when it's raining and
     * won't stop soon (nothing new to tell you).
     */
    fun outlook(nowSec: Long, slots: List<Slot>): Outlook? {
        val ahead = slots.filter { it.endSec > nowSec }.sortedBy { it.endSec }.take(8)
        if (ahead.size < 2) return null
        val cur = ahead[0]
        val bars = ahead.map { bar(it.mm) }
        val hour = ahead.filter { it.endSec - SLOT < nowSec + 3600 }
        val strength = strength(hour.maxOf { it.mm })
        return if (cur.mm < WET) {
            val first = ahead.drop(1).firstOrNull { it.mm >= WET } ?: return null
            val start = first.endSec - SLOT
            if (start - nowSec > 3600) return null
            Outlook(Kind.Starts, start, first.snowCm > 0.0, bars, strength)
        } else {
            val dry = ahead.drop(1).firstOrNull { it.mm < WET } ?: return null
            val stop = dry.endSec - SLOT
            if (stop - nowSec > 3600) return null
            Outlook(Kind.Stops, stop, cur.snowCm > 0.0, bars, strength)
        }
    }

    /** A bar's height: a drizzle still shows, a downpour fills it. */
    fun bar(mm: Double): Float = if (mm < 0.02) 0f else sqrt((mm / 2.0).coerceIn(0.0, 1.0)).toFloat().coerceAtLeast(0.12f)

    fun strength(mm: Double): String = when {
        mm < 0.6 -> "light"
        mm < 2.0 -> "steady"
        else -> "heavy"
    }

    /** Whole minutes from now, rounded up ("in 12 min"). */
    fun minutes(nowSec: Long, atSec: Long): Int = ((atSec - nowSec + 59) / 60).toInt().coerceAtLeast(0)

    /** What the island shows on the right: "in 12 min", or "now". */
    fun value(nowSec: Long, o: Outlook): String {
        val m = minutes(nowSec, o.atSec)
        return if (m <= 0) "now" else "in $m min"
    }

    fun title(o: Outlook): String {
        val what = if (o.snow) "Snow" else "Rain"
        return if (o.kind == Kind.Starts) what else "$what stops"
    }

    fun labels(count: Int): List<String> = when {
        count >= 8 -> listOf("Now", "1 hr", "2 hr")
        else -> listOf("Now", "${count * 15} min")
    }
}

/**
 * Rain in minutes: when rain or snow is about to start (or about to stop) where you
 * are, a live activity shows "Rain in 12 min" with a chart of the next two hours.
 * Checks every 10 minutes while the screen is on, only with location and internet.
 */
object RainMinutes {
    private const val ID = "rain"
    private const val SKY = 0xFF64D2FF.toInt()
    private const val SNOW = 0xFFE5E5EA.toInt()

    private var lastFetch = 0L
    private var fetchedAt = 0L
    private var outlook: RainRules.Outlook? = null
    /** "Hide" keeps it away until the outlook changes (or for 2 hours). */
    private var hiddenKey: String? = null
    private var hiddenUntil = 0L

    suspend fun loop(app: Context) {
        val power = app.getSystemService(PowerManager::class.java)
        while (true) {
            runCatching { tick(app, power?.isInteractive != false) }
            delay(60_000)
        }
    }

    private fun tick(app: Context, screenOn: Boolean) {
        if (!KineticSettings.current.islandRain) {
            outlook = null
            LiveHub.remove(ID)
            return
        }
        val now = System.currentTimeMillis()
        if (screenOn && now - lastFetch >= 10 * 60_000L) {
            lastFetch = now
            if (com.kinetic.launcher.Net.online()) {
                fetch(app)?.let {
                    outlook = it.getOrNull()
                    fetchedAt = now
                }
            }
        }
        show(app, now)
    }

    private fun show(app: Context, now: Long) {
        val o = outlook
        val nowSec = now / 1000
        val stale = now - fetchedAt > 25 * 60_000L
        val over = o != null && o.kind == RainRules.Kind.Stops && nowSec > o.atSec + 5 * 60
        val key = o?.let { "${it.kind}${it.atSec / 1800}" }
        val hidden = key != null && key == hiddenKey && now < hiddenUntil
        if (o == null || stale || over || hidden) {
            LiveHub.remove(ID)
            return
        }
        val at = hhmm(o.atSec * 1000)
        val detail = if (o.kind == RainRules.Kind.Starts) {
            "${o.strength.replaceFirstChar { it.uppercase() }} ${if (o.snow) "snow" else "rain"} from about $at"
        } else {
            "Should stop around $at"
        }
        LiveHub.put(
            Live(
                ID, if (o.snow) "❄" else "☂", RainRules.title(o), detail,
                value = RainRules.value(nowSec, o),
                accent = if (o.snow) SNOW else SKY,
                priority = 1,
                bars = o.bars,
                barsLabels = RainRules.labels(o.bars.size),
                actions = listOf(
                    LiveAction("Hide") {
                        hiddenKey = key
                        hiddenUntil = System.currentTimeMillis() + 2 * 3600_000L
                        LiveHub.remove(ID)
                    },
                ),
            ),
        )
    }

    /** Null when it couldn't check; a Result holding null when it's simply dry. */
    private fun fetch(app: Context): Result<RainRules.Outlook?>? {
        val (lat, lon) = location(app) ?: return null
        val json = getJson(
            "https://api.open-meteo.com/v1/forecast?latitude=%.2f&longitude=%.2f&minutely_15=precipitation,snowfall&past_minutely_15=1&forecast_minutely_15=9&timeformat=unixtime&timezone=GMT"
                .format(Locale.US, lat, lon),
        ) ?: return null
        val m = json.optJSONObject("minutely_15") ?: return null
        val time = m.optJSONArray("time") ?: return null
        val rain = m.optJSONArray("precipitation") ?: return null
        val snow = m.optJSONArray("snowfall")
        val slots = (0 until minOf(time.length(), rain.length())).map { i ->
            RainRules.Slot(time.optLong(i), rain.optDouble(i, 0.0).takeUnless { it.isNaN() } ?: 0.0, snow?.optDouble(i, 0.0)?.takeUnless { it.isNaN() } ?: 0.0)
        }
        return Result.success(RainRules.outlook(System.currentTimeMillis() / 1000, slots))
    }

    /** Your rough location (the same one the living wallpaper uses). */
    private fun location(app: Context): Pair<Double, Double>? {
        if (ContextCompat.checkSelfPermission(app, Manifest.permission.ACCESS_COARSE_LOCATION) != PackageManager.PERMISSION_GRANTED) return null
        val lm = app.getSystemService(LocationManager::class.java)
        val loc = lm?.let {
            listOf(LocationManager.FUSED_PROVIDER, LocationManager.NETWORK_PROVIDER, LocationManager.PASSIVE_PROVIDER, LocationManager.GPS_PROVIDER)
                .mapNotNull { p -> runCatching { it.getLastKnownLocation(p) }.getOrNull() }
                .maxByOrNull { it.time }
        }
        if (loc != null) return loc.latitude to loc.longitude
        val p = com.kinetic.wallpaper.WallpaperSignals.prefs(app)
        if (!p.contains("wp_lat")) return null
        return p.getFloat("wp_lat", 0f).toDouble() to p.getFloat("wp_lon", 0f).toDouble()
    }

    private fun getJson(url: String): JSONObject? = runCatching {
        val c = (java.net.URL(url).openConnection() as java.net.HttpURLConnection).apply {
            connectTimeout = 8_000
            readTimeout = 8_000
            setRequestProperty("User-Agent", "Kinetic-Launcher")
        }
        try {
            if (c.responseCode !in 200..299) null else JSONObject(c.inputStream.bufferedReader().readText())
        } finally {
            c.disconnect()
        }
    }.getOrNull()

    private fun hhmm(ms: Long) = SimpleDateFormat("h:mm a", Locale.getDefault()).format(Date(ms))
}
