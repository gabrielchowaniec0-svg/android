package com.kinetic.launcher.flights

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.util.SizeF
import android.view.View
import android.widget.RemoteViews
import com.kinetic.launcher.BuildConfig
import com.kinetic.launcher.KineticSettings
import com.kinetic.launcher.R

/**
 * The Flights widget, for the home screen and (with Good Lock ▸ LockStar) the lock screen:
 * your next flight with its gate and seat, and the barcode when it's tall enough. Tap it
 * for the full-screen boarding pass; the "1/2" chip steps through your flights.
 */
class FlightWidget : AppWidgetProvider() {

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        ids.forEach { runCatching { draw(context, manager, it) } }
    }

    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, options: Bundle) {
        runCatching { draw(context, manager, id) }
    }

    override fun onDeleted(context: Context, ids: IntArray) {
        prefs(context).edit().apply { ids.forEach { remove("at$it"); remove("when$it") } }.apply()
    }

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == NEXT) {
            val id = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, 0)
            prefs(context).edit().putInt("at$id", index(context, id) + 1).putLong("when$id", System.currentTimeMillis()).apply()
            runCatching { draw(context, AppWidgetManager.getInstance(context), id) }
        } else {
            super.onReceive(context, intent)
        }
    }

    companion object {
        private const val NEXT = "com.kinetic.launcher.flights.NEXT"

        private fun prefs(c: Context) = c.getSharedPreferences("flight_widget", Context.MODE_PRIVATE)

        /** Which flight a widget shows. Ten minutes after you stepped on, it's back to the next one. */
        private fun index(c: Context, id: Int): Int {
            val p = prefs(c)
            return if (System.currentTimeMillis() - p.getLong("when$id", 0) < 10 * 60_000L) p.getInt("at$id", 0) else 0
        }

        /** Redraws every Flights widget (after a change, and now and then so "Today" stays right). */
        fun refresh(context: Context) {
            if (BuildConfig.PULSE_BAR) return
            runCatching {
                val m = AppWidgetManager.getInstance(context) ?: return
                m.getAppWidgetIds(ComponentName(context, FlightWidget::class.java)).forEach { draw(context, m, it) }
            }
        }

        private fun draw(context: Context, manager: AppWidgetManager, id: Int) {
            KineticSettings.init(context)
            val now = System.currentTimeMillis()
            val list = FlightRules.upcoming(FlightStore.load(context), now)
            if (list.isEmpty()) {
                val v = RemoteViews(context.packageName, R.layout.widget_flight_empty)
                v.setOnClickPendingIntent(R.id.w_root, open(context, Intent(context, FlightsActivity::class.java)))
                manager.updateAppWidget(id, v)
                return
            }
            val i = index(context, id) % list.size
            val f = list[i]
            fun fill(layout: Int) = RemoteViews(context.packageName, layout).apply {
                val day = FlightRules.dayWords(f, FlightRules.today(now))
                val time = FlightRules.clock(f.departs)
                setTextViewText(R.id.w_flight, f.shown)
                setTextViewText(R.id.w_when, listOf(day, time).filter { it.isNotEmpty() }.joinToString(" "))
                setTextViewText(R.id.w_details, FlightRules.details(f).ifEmpty { if (f.hasPass) "Tap for boarding pass" else "Tap for details" })
                val next = Intent(context, FlightWidget::class.java).setAction(NEXT).putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
                setViewVisibility(R.id.w_next, if (list.size > 1) View.VISIBLE else View.GONE)
                setTextViewText(R.id.w_next, "${i + 1}/${list.size}")
                setContentDescription(R.id.w_next, "Flight ${i + 1} of ${list.size}. Show the next one")
                setOnClickPendingIntent(R.id.w_next, PendingIntent.getBroadcast(context, id, next, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE))
                setOnClickPendingIntent(R.id.w_root, open(context, PassActivity.intent(context, f.id)))
            }
            fun route(v: RemoteViews) = v.apply {
                setTextViewText(R.id.w_from, f.from.ifEmpty { "—" })
                setTextViewText(R.id.w_to, f.to.ifEmpty { "—" })
            }
            val small = fill(R.layout.widget_flight_small).apply {
                if (f.from.isNotEmpty() && f.to.isNotEmpty()) setTextViewText(R.id.w_flight, "${f.shown}  ${f.from}\u2192${f.to}")
            }
            // One row high (most lock screen widgets): two lines, with the gate next to the time.
            val tiny = fill(R.layout.widget_flight_small).apply {
                setViewPadding(R.id.w_root, dp(context, 10), dp(context, 2), dp(context, 10), dp(context, 2))
                setViewVisibility(R.id.w_details, View.GONE)
                setTextViewText(R.id.w_when, listOf(FlightRules.dayWords(f, FlightRules.today(now)), FlightRules.clock(f.departs), f.gate).filter { it.isNotEmpty() }.joinToString(" "))
            }
            val sizes = mutableMapOf(SizeF(60f, 40f) to tiny, SizeF(100f, 78f) to small, SizeF(200f, 114f) to route(fill(R.layout.widget_flight)))
            val code = if (f.hasCode && KineticSettings.current.flightsOnLock) PassReader.barcode(f.codeFormat, f.codeData, 480) else null
            if (code != null) {
                val wide = PassReader.isWide(f.codeFormat)
                sizes[SizeF(200f, if (wide) 190f else 240f)] = route(fill(R.layout.widget_flight_pass)).apply { setImageViewBitmap(R.id.w_code, code) }
            }
            manager.updateAppWidget(id, RemoteViews(sizes))
        }

        private fun dp(c: Context, n: Int) = (n * c.resources.displayMetrics.density).toInt()

        private fun open(context: Context, intent: Intent): PendingIntent = PendingIntent.getActivity(
            context, 0, intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }
}
