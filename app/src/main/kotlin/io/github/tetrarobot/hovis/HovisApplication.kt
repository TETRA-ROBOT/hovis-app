package io.github.tetrarobot.hovis

import android.app.Application
import io.github.tetrarobot.hovis.data.Prefs
import io.github.tetrarobot.hovis.link.RobotLink
import io.github.tetrarobot.hovis.link.ServoBus

/** Holds the app-wide singletons so the Bluetooth link survives screen changes. */
class HovisApplication : Application() {
    lateinit var prefs: Prefs
        private set
    lateinit var link: RobotLink
        private set
    /** Wired USB-serial link for the HerkuleX servo test screen. */
    lateinit var servoBus: ServoBus
        private set

    override fun onCreate() {
        super.onCreate()
        prefs = Prefs(this)
        link = RobotLink(this, prefs)
        servoBus = ServoBus(this)
    }
}
