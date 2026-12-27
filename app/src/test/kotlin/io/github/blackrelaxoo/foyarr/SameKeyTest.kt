package io.github.blackrelaxoo.foyarr

import android.app.Application
import android.content.pm.PackageInfo
import android.content.pm.Signature
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.blackrelaxoo.foyarr.update.SystemInstaller
import io.github.blackrelaxoo.foyarr.update.isSignedLikeThisApp
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * An update has to be Foyarr, signed with the key of the installed app (A2). What Android reads out
 * of an APK is made up here; `SameKeyOnTvTest` asks a real Android.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [25, 35], application = Application::class)
@Suppress("DEPRECATION")
class SameKeyTest {
    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val apk = File(context.cacheDir, "foyarr.apk").apply { writeBytes(ByteArray(16)) }
    private val ours = Signature("aa01")
    private val another = Signature("bb02")

    private fun installed(vararg keys: Signature) {
        shadowOf(context.packageManager).getInternalMutablePackageInfo(context.packageName).signatures = arrayOf(*keys)
    }

    private fun downloaded(vararg keys: Signature, name: String = context.packageName) {
        shadowOf(context.packageManager).setPackageArchiveInfo(apk.path, PackageInfo().apply { packageName = name; signatures = arrayOf(*keys) })
    }

    @Test
    fun `only the installed app's own key is accepted`() {
        installed(ours)
        downloaded(ours)
        assertTrue(isSignedLikeThisApp(context, apk))
        downloaded(another)
        assertFalse("another key", isSignedLikeThisApp(context, apk))
        downloaded(ours, another)
        assertFalse("one more key", isSignedLikeThisApp(context, apk))
        downloaded()
        assertFalse("no key", isSignedLikeThisApp(context, apk))
        downloaded(ours, name = "com.example.other")
        assertFalse("another app", isSignedLikeThisApp(context, apk))
        installed()
        downloaded()
        assertFalse("nothing to compare", isSignedLikeThisApp(context, apk))
    }

    @Test
    fun `a file that is no app is refused`() {
        installed(ours)
        assertFalse(isSignedLikeThisApp(context, File(context.cacheDir, "nothing.apk")))
    }

    @Test
    fun `an update with another key never reaches Android's installer`() {
        // Android gives an app its own signature permission when it is installed (Android 12 and older
        // use it for the installer's answer); Robolectric does not.
        shadowOf(context).grantPermissions("${context.packageName}.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION")
        installed(ours)
        downloaded(another)
        assertThrows(SecurityException::class.java) { runBlocking { SystemInstaller(context).install(apk) {} } }
        assertEquals(emptyList<Any>(), context.packageManager.packageInstaller.allSessions)
        downloaded(ours)
        runBlocking { SystemInstaller(context).install(apk) {} }
        assertEquals("the right key does", 1, context.packageManager.packageInstaller.allSessions.size)
    }
}
