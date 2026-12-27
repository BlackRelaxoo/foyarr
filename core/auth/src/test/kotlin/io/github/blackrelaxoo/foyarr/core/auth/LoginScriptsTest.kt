package io.github.blackrelaxoo.foyarr.core.auth

import io.github.blackrelaxoo.foyarr.core.auth.proxylogin.FillPlan
import io.github.blackrelaxoo.foyarr.core.auth.proxylogin.FillValue
import io.github.blackrelaxoo.foyarr.core.auth.proxylogin.LoginScripts
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LoginScriptsTest {
    private val scripts = LoginScripts(ChromiumLoginBrowser.assets)

    @Test
    fun `a click-only plan still carries an empty list of values`() {
        val script = scripts.fill(FillPlan(click = "f2"))
        assertTrue(script, script.contains(""""values":[]"""))
        assertTrue(!script.contains("FOYARR_PLAN"))
    }

    @Test
    fun `values with quotes cannot break out of the script`() {
        val script = scripts.fill(FillPlan(listOf(FillValue("f1", """a"); alert(1); ("""))))
        assertTrue(script.contains("""a\"); alert(1); ("""))
    }

    @Test
    fun `keyboard command is embedded as json`() {
        assertTrue(scripts.keyboard("type", "x\"y").contains("""{"op":"type","text":"x\"y"}"""))
    }

    @Test
    fun `webview results are unquoted`() {
        assertEquals("""{"url":"a"}""", LoginScripts.unquote(""""{\"url\":\"a\"}""""))
        assertEquals("missing", LoginScripts.unquote("\"missing\""))
        assertNull(LoginScripts.unquote("null"))
        assertNull(scripts.parseSnapshot("not json"))
        assertEquals("a", scripts.parseSnapshot("""{"url":"a","extra":1}""")!!.url)
    }
}
