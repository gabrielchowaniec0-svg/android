package com.kinetic.launcher.ui

import android.content.Context
import com.kinetic.launcher.island.CountdownRules
import com.kinetic.launcher.island.Countdowns
import com.kinetic.launcher.ui.KineticCommands.Ready
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** "countdown to christmas", "countdowns", "remove countdown christmas". */
internal object CountdownCommands {
    private fun answer(title: String, sub: String) = Ready("⏳", title, sub, "OK", answer = true, done = title) { false }

    fun pin(context: Context, label: String, date: LocalDate?, minute: Int?): Ready {
        val zone = ZoneId.systemDefault()
        val (at, found) = if (date != null) CountdownRules.at(date, minute, zone) to false
        else Countdowns.lookUp(context, label) ?: return answer(
            "When is ${label.replaceFirstChar { it.lowercase() }}?",
            "Add the date, like \u201Ccountdown to ${label.lowercase(Locale.US)} on March 3\u201D",
        )
        val now = System.currentTimeMillis()
        if (at <= now) return answer("That's already passed", "Pick a day that's still coming")
        val pinned = Countdowns.load(context)
        if (pinned.size >= CountdownRules.MAX && pinned.none { it.label.equals(label, ignoreCase = true) }) {
            return answer(
                "You already have ${CountdownRules.MAX} countdowns",
                "Remove one first, like \u201Cremove countdown ${pinned.first().label.lowercase(Locale.US)}\u201D",
            )
        }
        val left = CountdownRules.value(now, at, zone)
        val day = CountdownRules.day(at, zone).format(DateTimeFormatter.ofPattern("EEEE, MMMM d", Locale.getDefault()))
        val sub = listOfNotNull(day, if (found) "found in your calendar" else null, "shows in the island").joinToString(" · ")
        return Ready("⏳", "$label · $left", sub, "Pin", done = "Pinned: $label, $left to go") { ctx ->
            Countdowns.add(ctx, label, at)
        }
    }

    fun list(context: Context): Ready {
        val all = Countdowns.load(context)
        if (all.isEmpty()) return answer("No countdowns yet", "Write \u201Ccountdown to christmas\u201D to pin one")
        val zone = ZoneId.systemDefault()
        val now = System.currentTimeMillis()
        val parts = all.map { "${it.label}: ${CountdownRules.value(now, it.at, zone)}" }
        return answer(parts.first(), parts.drop(1).joinToString(" · ").ifEmpty { "Remove with \u201Cremove countdown ${all.first().label.lowercase(Locale.US)}\u201D" })
    }

    /** [query] null = the newest one; "*" = all of them. */
    fun remove(context: Context, query: String?): Ready {
        val all = Countdowns.load(context)
        if (all.isEmpty()) return answer("No countdowns to remove", "")
        if (query == "*") {
            return Ready("⏳", "Remove all ${all.size} countdowns", "", "Remove", done = "Countdowns removed") { ctx ->
                Countdowns.clear(ctx)
                true
            }
        }
        val hit = CountdownRules.pick(all.sortedBy { it.id }, { it.label }, query)
            ?: return answer("No countdown called \u201C$query\u201D", "Yours: " + all.joinToString(", ") { it.label })
        return Ready("⏳", "Remove countdown: ${hit.label}", "", "Remove", done = "Removed: ${hit.label}") { ctx ->
            Countdowns.remove(ctx, hit.id)
            true
        }
    }
}
