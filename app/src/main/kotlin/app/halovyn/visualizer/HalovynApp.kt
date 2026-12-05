package app.halovyn.visualizer

import android.app.Application

class HalovynApp : Application() {
    override fun onCreate() {
        super.onCreate()
        CrashCatch.install(this)
    }
}
