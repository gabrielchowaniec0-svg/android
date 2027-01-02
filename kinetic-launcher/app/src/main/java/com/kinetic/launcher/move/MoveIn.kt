package com.kinetic.launcher.move

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import com.kinetic.launcher.FocusModes
import com.kinetic.launcher.FocusScheduler
import com.kinetic.launcher.FocusTriggers
import com.kinetic.launcher.KineticApp
import com.kinetic.launcher.KineticSettings
import com.kinetic.launcher.flights.FlightStore
import com.kinetic.launcher.island.Countdowns
import com.kinetic.launcher.search.AiModel
import com.kinetic.wallpaper.DiagLog
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** Pulse Bar's side of moving in: copies everything from Kinetic, so Kinetic can then be deleted. */
object MoveIn {
    sealed interface State {
        data object Idle : State
        data object Copying : State
        data class Done(val flights: Int, val model: Boolean) : State
        data class Failed(val why: String) : State
    }

    private val _state = MutableStateFlow<State>(State.Idle)
    val state: StateFlow<State> = _state.asStateFlow()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val root = Uri.parse("content://${MoveRules.AUTHORITY}")

    fun kineticInstalled(c: Context) = runCatching { c.packageManager.getPackageInfo(MoveRules.KINETIC, 0) }.isSuccess
    fun moved(c: Context) = KineticApp.pen(c).getBoolean(MOVED, false)

    private fun list(c: Context): Bundle? = runCatching { c.contentResolver.call(root, "list", null, null) }.getOrNull()

    fun start(context: Context) {
        val c = context.applicationContext
        if (_state.value == State.Copying) return
        _state.value = State.Copying
        scope.launch {
            _state.value = runCatching { copy(c) }.getOrElse {
                DiagLog.e("move", "couldn't move in", it)
                State.Failed("Something went wrong. Nothing in Kinetic was changed")
            }
        }
    }

    private fun copy(c: Context): State {
        val what = list(c) ?: return State.Failed("Update Kinetic first (Kinetic settings \u25B8 Updates), then try again")
        fun read(path: String) = c.contentResolver.openInputStream(root.buildUpon().appendPath(path).build())!!.use { it.reader().readText() }

        // Read everything before changing anything here.
        val settings = MoveRules.decode(read("settings"))
        val flights = FlightStore.decode(read("flights"))

        for (name in what.getStringArrayList("pictures").orEmpty().filter(MoveRules::safeName)) {
            c.contentResolver.openInputStream(root.buildUpon().appendPath("picture").appendPath(name).build())?.use { FlightStore.bringPicture(c, name, it) }
        }
        FlightStore.bringIn(c, flights)

        for ((file, values) in settings) {
            val e = c.getSharedPreferences(file, Context.MODE_PRIVATE).edit()
            for ((k, v) in values) when (v) {
                is Boolean -> e.putBoolean(k, v)
                is Int -> e.putInt(k, v)
                is Long -> e.putLong(k, v)
                is Float -> e.putFloat(k, v)
                is String -> e.putString(k, v)
                is Set<*> -> e.putStringSet(k, v.map { it.toString() }.toSet())
            }
            e.commit()
        }
        KineticSettings.init(c)
        FocusModes.reload(c)
        Countdowns.reload(c)
        runCatching { FocusScheduler.scheduleNext(c) }
        runCatching { FocusTriggers.registerPlaces(c) }
        // Alarms belong to the app that set them, so Pulse Bar sets its own.
        runCatching { com.kinetic.launcher.ui.Homework.rescheduleAll(c) }

        // The AI model is big, so it follows on its own (Search shows how far it is).
        val model = what.getLong("model") > 0 && AiModel.complete(c) == null
        if (model) AiModel.copyFrom(c, root.buildUpon().appendPath("model").build())
        KineticApp.pen(c).edit().putBoolean(MOVED, true).apply()
        return State.Done(flights.size, model)
    }

    /** True if Kinetic's Vault was set up, or there's no way to tell. */
    fun vaultMayHaveThings(c: Context) = list(c)?.getBoolean("vault") ?: true

    fun openVault(c: Context) = runCatching {
        c.startActivity(Intent().setComponent(ComponentName(MoveRules.KINETIC, "${MoveRules.KINETIC}.shortcut.Vault")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }.isSuccess

    /** Android asks once more before it deletes anything. */
    fun deleteKinetic(c: Context) = runCatching {
        c.startActivity(Intent(Intent.ACTION_DELETE, Uri.parse("package:${MoveRules.KINETIC}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }.isSuccess

    private const val MOVED = "moved_from_kinetic"
}
