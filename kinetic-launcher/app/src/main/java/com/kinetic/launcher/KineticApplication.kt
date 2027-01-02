package com.kinetic.launcher

import android.app.Application
import com.kinetic.wallpaper.DiagLog

/** Runs first in every Kinetic process: sets up the problem log (crashes are recorded on the phone). */
class KineticApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        KineticApp.init(this)
        DiagLog.init(this)
        DiagLog.i("app", "started")
        // Not in the helper processes (the AI model, the plane spotter).
        if (BuildConfig.PULSE_BAR && getProcessName() == packageName) PulseCore.start(this)
    }
}
