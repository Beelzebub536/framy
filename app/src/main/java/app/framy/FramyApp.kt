package app.framy

import android.app.Application

class FramyApp : Application() {
    companion object {
        /** True while MainActivity is on screen: new mail/Canvas items then make no sound or pop-up. */
        @Volatile var visible = false
    }

    override fun onCreate() {
        super.onCreate()
        Prefs.init(this)
        Secrets.init(this)
        Store.init(filesDir)
        Notify.channels(this)
        Tick.arm(this)
    }
}
