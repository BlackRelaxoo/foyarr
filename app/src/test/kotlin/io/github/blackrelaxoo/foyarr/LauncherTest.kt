package io.github.blackrelaxoo.foyarr

import android.content.Intent
import android.content.pm.PackageManager
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * Installers and file managers offer "Open" only for a LAUNCHER activity; TV home screens list
 * LEANBACK_LAUNCHER ones. Both lead to the one main activity, so no home screen shows the app twice.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [35], application = android.app.Application::class)
class LauncherTest {
    private val context = ApplicationProvider.getApplicationContext<android.content.Context>()
    private val packages: PackageManager = context.packageManager

    private fun launchers(category: String) = packages.queryIntentActivities(
        Intent(Intent.ACTION_MAIN).addCategory(category).setPackage(context.packageName),
        0,
    ).map { it.activityInfo.name }

    @Test
    fun `one activity for phones, installers and TV home screens`() {
        val main = MainActivity::class.java.name
        assertEquals(listOf(main), launchers(Intent.CATEGORY_LAUNCHER))
        assertEquals(listOf(main), launchers(Intent.CATEGORY_LEANBACK_LAUNCHER))
        assertEquals(main, packages.getLaunchIntentForPackage(context.packageName)?.component?.className)
        assertEquals(main, packages.getLeanbackLaunchIntentForPackage(context.packageName)?.component?.className)
    }
}
