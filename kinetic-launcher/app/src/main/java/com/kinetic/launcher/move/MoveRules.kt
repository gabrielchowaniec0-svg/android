package com.kinetic.launcher.move

import org.json.JSONArray
import org.json.JSONObject

/** What moves from Kinetic to Pulse Bar, and how it's written down on the way. The Vault never does. */
object MoveRules {
    const val KINETIC = "com.kinetic.launcher"
    const val PULSE_BAR = "com.pulsebar.app"
    const val AUTHORITY = "$KINETIC.move"

    /** The settings files that move. Nothing else is ever handed over. */
    val FILES = listOf("kinetic_settings", "kinetic_pen", "island_search", "island_game", "plane_log")

    /** Things that only make sense in the app they're in (what's running now, the Vault's app locks). */
    private val STAYS = setOf(
        "locked_apps", "secure_screenshot", "intruder_photo",
        "focus_active", "focus_auto", "focus_prev_filter", "focus_dim",
        "island_wanted", "island_off_told", "snooze_until",
    )

    fun moves(key: String) = key !in STAYS && !key.startsWith("vault")

    /** A picture's file name, never a path to somewhere else. */
    fun safeName(name: String) = Regex("[A-Za-z0-9_-]+\\.jpg").matches(name)

    fun encode(files: Map<String, Map<String, Any?>>): String {
        val all = JSONObject()
        for ((file, values) in files) {
            val o = JSONObject()
            for ((k, v) in values) {
                if (!moves(k)) continue
                val (type, value) = when (v) {
                    is Boolean -> "b" to v
                    is Int -> "i" to v
                    is Long -> "l" to v
                    is Float -> "f" to v.toString()
                    is String -> "s" to v
                    is Set<*> -> "set" to JSONArray(v.map { it.toString() })
                    else -> continue
                }
                o.put(k, JSONObject().put("t", type).put("v", value))
            }
            all.put(file, o)
        }
        return all.toString()
    }

    fun decode(text: String): Map<String, Map<String, Any>> {
        val all = JSONObject(text)
        return FILES.filter { all.has(it) }.associateWith { file ->
            val o = all.getJSONObject(file)
            buildMap {
                for (k in o.keys()) {
                    if (!moves(k)) continue
                    val e = o.getJSONObject(k)
                    when (e.getString("t")) {
                        "b" -> put(k, e.getBoolean("v"))
                        "i" -> put(k, e.getInt("v"))
                        "l" -> put(k, e.getLong("v"))
                        "f" -> put(k, e.getString("v").toFloat())
                        "s" -> put(k, e.getString("v"))
                        "set" -> e.getJSONArray("v").let { a -> put(k, (0 until a.length()).map { a.getString(it) }.toSet()) }
                    }
                }
            }
        }
    }
}
