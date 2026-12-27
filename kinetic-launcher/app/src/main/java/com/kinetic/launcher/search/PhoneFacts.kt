package com.kinetic.launcher.search

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.os.BatteryManager
import android.os.Bundle
import android.provider.CalendarContract
import androidx.core.content.ContextCompat
import com.kinetic.launcher.ui.SmartSearch
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.URL
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/** What the AI's lookups can know about this phone. */
internal class PhoneFacts(private val context: Context, private val asked: Bundle) : AiTools.Phone {
    override fun now(): ZonedDateTime = ZonedDateTime.now()

    override fun where(): AiTools.Place? =
        if (!asked.containsKey("lat")) null else AiTools.Place("your area", asked.getDouble("lat"), asked.getDouble("lon"))

    override fun fahrenheit(): Boolean = Locale.getDefault().country in setOf("US", "LR", "MM")

    override fun battery(): String {
        val b = context.getSystemService(BatteryManager::class.java)
        return "${b.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)}%, ${if (b.isCharging) "charging" else "not charging"}"
    }

    override fun calculate(sum: String): String? = SmartSearch.calculate(sum)

    override fun events(from: LocalDate, until: LocalDate): List<String>? {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CALENDAR) != PackageManager.PERMISSION_GRANTED) return null
        val zone = ZoneId.systemDefault()
        val start = from.atStartOfDay(zone).toInstant().toEpochMilli()
        val end = until.atStartOfDay(zone).toInstant().toEpochMilli() - 1
        val uri = CalendarContract.Instances.CONTENT_URI.buildUpon().also {
            ContentUris.appendId(it, start)
            ContentUris.appendId(it, end)
        }.build()
        val out = ArrayList<String>()
        context.contentResolver.query(
            uri, arrayOf(CalendarContract.Instances.TITLE, CalendarContract.Instances.BEGIN, CalendarContract.Instances.ALL_DAY, CalendarContract.Instances.EVENT_LOCATION),
            null, null, "${CalendarContract.Instances.BEGIN} ASC",
        )?.use { c ->
            while (c.moveToNext() && out.size < 20) {
                val allDay = c.getInt(2) == 1
                // All-day events are kept in UTC.
                val at = Instant.ofEpochMilli(c.getLong(1)).atZone(if (allDay) ZoneOffset.UTC else zone)
                if (allDay && (at.toLocalDate() < from || at.toLocalDate() >= until)) continue
                val place = c.getString(3)?.takeIf { it.isNotBlank() }?.let { " at ${it.take(60)}" }.orEmpty()
                out += at.format(DAY) + (if (allDay) ", all day" else ", " + at.format(CLOCK)) + ": " + c.getString(0).orEmpty().ifBlank { "Event" }.take(80) + place
            }
        }
        return out
    }

    private companion object {
        val DAY: DateTimeFormatter = DateTimeFormatter.ofPattern("EEEE MMM d", Locale.US)
        val CLOCK: DateTimeFormatter = DateTimeFormatter.ofPattern("h:mm a", Locale.US)
    }
}

/** Fetches text from real websites for the AI's lookups: https only, never the home network, never more than it needs. */
internal object AiWeb {
    private const val MOST = 1_500_000

    fun get(address: String): String {
        var url = address
        repeat(5) {
            check(AiTools.allowed(url)) { "not allowed" }
            val u = URL(url)
            check(InetAddress.getAllByName(u.host).none { it.isLoopbackAddress || it.isAnyLocalAddress || it.isLinkLocalAddress || it.isSiteLocalAddress || it.isMulticastAddress }) { "not a public site" }
            val c = u.openConnection() as HttpURLConnection
            try {
                c.connectTimeout = 6000
                c.readTimeout = 12_000
                // Redirects are followed by hand, so each stop is checked too.
                c.instanceFollowRedirects = false
                c.setRequestProperty("User-Agent", "Kinetic-Launcher (https://github.com/gabrielchowaniec0-svg/android)")
                val code = c.responseCode
                if (code in 300..399) {
                    url = URL(u, c.getHeaderField("Location") ?: error("no address")).toString()
                    return@repeat
                }
                check(code == 200) { "answered $code" }
                val type = c.contentType.orEmpty().lowercase()
                check(type.isEmpty() || "text" in type || "json" in type || "xml" in type) { "not text" }
                val out = ByteArrayOutputStream()
                c.inputStream.use { i ->
                    val buf = ByteArray(16 * 1024)
                    while (out.size() < MOST) {
                        val n = i.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                    }
                }
                val set = Regex("charset=\"?([\\w-]+)").find(type)?.groupValues?.get(1)
                return String(out.toByteArray(), runCatching { charset(set ?: "utf-8") }.getOrDefault(Charsets.UTF_8))
            } finally {
                c.disconnect()
            }
        }
        error("too many redirects")
    }
}
