package io.github.blackrelaxoo.foyarr.update

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** What a real Android reads out of an APK: the app's own passes as its update, another app's does not. */
@RunWith(AndroidJUnit4::class)
class SameKeyOnTvTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()

    @Test
    fun onlyTheOwnAppWithItsOwnKeyIsAccepted() {
        val app = instrumentation.targetContext
        assertTrue(isSignedLikeThisApp(app, File(app.packageCodePath)))
        assertFalse("same key, another app", isSignedLikeThisApp(app, File(instrumentation.context.packageCodePath)))
        assertFalse("another app, another key", isSignedLikeThisApp(app, File(app.packageManager.getApplicationInfo("com.android.settings", 0).sourceDir)))
    }
}
