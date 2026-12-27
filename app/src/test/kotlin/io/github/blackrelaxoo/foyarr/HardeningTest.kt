package io.github.blackrelaxoo.foyarr

import android.app.Application
import android.webkit.CookieManager
import android.webkit.WebView
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.blackrelaxoo.foyarr.signin.LanAddress
import io.github.blackrelaxoo.foyarr.signin.WebViewLoginBrowser
import java.net.InetAddress
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.xmlpull.v1.XmlPullParser

/** Small findings of docs/AUDIT.md that need nothing on screen. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [35], application = Application::class)
class HardeningTest {
    private val context: Application = ApplicationProvider.getApplicationContext()

    @Test
    fun `L2 - the phone page is offered on private addresses only`() {
        fun usable(address: String) = LanAddress.usable(InetAddress.getByName(address))
        listOf("192.168.178.40", "10.0.0.7", "172.16.0.1", "172.31.255.1", "100.64.0.9", "100.127.255.1").forEach { assertTrue(it, usable(it)) }
        listOf("203.0.113.7", "8.8.8.8", "172.15.0.1", "172.32.0.1", "100.63.0.1", "100.128.0.1", "192.169.0.1", "127.0.0.1", "169.254.3.4", "2001:db8::7", "fd00::7")
            .forEach { assertFalse(it, usable(it)) }
    }

    @Test
    fun `L5 - every area Android knows is left out of backup and transfer`() {
        val left = mutableMapOf<String, MutableSet<String>>()
        var section = ""
        val xml = context.resources.getXml(R.xml.data_extraction_rules)
        while (xml.next() != XmlPullParser.END_DOCUMENT) {
            if (xml.eventType != XmlPullParser.START_TAG) continue
            if (xml.name == "exclude") left.getOrPut(section) { mutableSetOf() } += xml.getAttributeValue(null, "domain") else section = xml.name
        }
        val areas = listOf("root", "file", "database", "sharedpref")
        val all = (areas + "external" + areas.map { "device_$it" }).toSet()
        assertEquals(mapOf("cloud-backup" to all, "device-transfer" to all), left.toMap())
    }

    @Test
    fun `L8 - removing the server clears the login pages' cookies and cached pictures`() {
        CookieManager.getInstance().setCookie("https://login.example.com", "session=1")
        var opened: WebView? = null
        WebViewLoginBrowser.forgetEverything(context) { WebView(it).also { view -> opened = view } }
        assertFalse(CookieManager.getInstance().hasCookies())
        val view = shadowOf(opened!!)
        assertTrue(view.wasClearCacheCalled())
        assertTrue("on the disk too", view.didClearCacheIncludeDiskFiles())
        assertTrue(view.wasDestroyCalled())
    }
}
