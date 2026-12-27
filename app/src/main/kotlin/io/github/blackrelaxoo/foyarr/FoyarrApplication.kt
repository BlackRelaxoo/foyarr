package io.github.blackrelaxoo.foyarr

import android.app.Application
import android.os.StrictMode

class FoyarrApplication : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        if (BuildConfig.DEBUG) watchMainThread()
        container = AppContainer(this)
    }

    /** Debug builds only: files, network and leaks on the wrong thread show in logcat under "StrictMode". */
    private fun watchMainThread() {
        StrictMode.setThreadPolicy(StrictMode.ThreadPolicy.Builder().detectAll().penaltyLog().build())
        StrictMode.setVmPolicy(
            StrictMode.VmPolicy.Builder()
                .detectActivityLeaks().detectLeakedClosableObjects().detectLeakedRegistrationObjects().detectLeakedSqlLiteObjects()
                .penaltyLog().build(),
        )
    }
}
