package com.kinetic.launcher.search

import android.content.ComponentName
import android.content.Context
import android.content.pm.LauncherActivityInfo
import android.content.pm.LauncherApps
import android.os.UserHandle
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap
import com.kinetic.launcher.BuildConfig
import com.kinetic.launcher.ui.Fuzzy
import com.kinetic.launcher.ui.KineticCommands
import com.kinetic.security.StealthCustomizationManager

/** The apps island search can find. Only names are kept; icons are loaded for the few that show. */
class SearchApps(context: Context) {
    data class App(val label: String, val component: ComponentName, val user: UserHandle, internal val info: LauncherActivityInfo) {
        val key get() = component.flattenToShortString() + "#" + user.hashCode()
        val packageName: String get() = component.packageName
    }

    private val app = context.applicationContext
    private val launcher = app.getSystemService(LauncherApps::class.java)
    private val icons = LruCache<String, ImageBitmap>(40)
    private val recents = app.getSharedPreferences("island_search", Context.MODE_PRIVATE)

    @Volatile
    private var all: List<App> = emptyList()

    /** Reads the list again (off the main thread). */
    fun refresh() {
        val hidden = hidden() ?: run {
            // Can't tell which apps you've hidden: show none rather than give one away.
            all = emptyList()
            return
        }
        KineticCommands.hiddenPackages = KineticCommands.hiddenPackages + hidden
        all = launcher.profiles.flatMap { user ->
            launcher.getActivityList(null, user).mapNotNull { i ->
                val c = i.componentName
                // Kinetic's own "system apps" (Settings, Flights…) count; Kinetic itself doesn't.
                if (c.packageName == app.packageName && !c.className.contains(".shortcut.")) return@mapNotNull null
                if (c.packageName in hidden) return@mapNotNull null
                App(i.label?.toString() ?: c.packageName, c, user, i)
            }
        }
    }

    /**
     * Apps you've hidden, disguised or locked behind the Kinetic code. They stay out of here:
     * this search can be opened over anything, by anyone holding the phone.
     */
    private fun hidden(): Set<String>? {
        if (BuildConfig.PULSE_BAR) return emptySet()
        return runCatching {
            val s = StealthCustomizationManager(app)
            s.privateApps.value + s.masks.value.keys +
                com.kinetic.wallpaper.WallpaperSignals.prefs(app).getStringSet("locked_apps", emptySet()).orEmpty()
        }.getOrNull()
    }

    fun find(query: String, limit: Int = 5): List<App> = rank(all, query, limit) { it.label }

    /** The last few apps opened from here. */
    fun recent(limit: Int = 5): List<App> {
        val keys = recents.getString("recent", null)?.split('\n').orEmpty()
        val byKey = all.associateBy { it.key }
        return keys.mapNotNull { byKey[it] }.take(limit)
    }

    fun open(a: App): Boolean = runCatching { launcher.startMainActivity(a.component, a.user, null, null) }.isSuccess.also { ok ->
        if (ok) {
            val old = recents.getString("recent", null)?.split('\n').orEmpty()
            recents.edit().putString("recent", (listOf(a.key) + old.filter { it != a.key }).take(12).joinToString("\n")).apply()
        }
    }

    fun icon(a: App): ImageBitmap? = icons.get(a.key) ?: runCatching {
        val dm = app.resources.displayMetrics
        val px = (52 * dm.density).toInt()
        a.info.getBadgedIcon(dm.densityDpi).toBitmap(px, px).asImageBitmap()
    }.getOrNull()?.also { icons.put(a.key, it) }

    companion object {
        /** Names that start with what you typed, then words that do, then anywhere; typos forgiven if nothing fits. */
        fun <T> rank(all: List<T>, query: String, limit: Int, label: (T) -> String): List<T> {
            val q = query.trim()
            if (q.isEmpty()) return emptyList()
            return all.mapNotNull { a ->
                val l = label(a)
                val score = when {
                    l.startsWith(q, true) -> 0
                    l.split(' ', '-', '.').any { it.startsWith(q, true) } -> 1
                    q.length > 1 && l.contains(q, true) -> 2
                    else -> return@mapNotNull null
                }
                score to a
            }.sortedWith(compareBy({ it.first }, { label(it.second).lowercase() })).map { it.second }.take(limit).ifEmpty {
                all.mapNotNull { a -> Fuzzy.score(q, label(a)).takeIf { it > 0 }?.let { it to a } }
                    .sortedByDescending { it.first }.map { it.second }.take(limit)
            }
        }
    }
}
