package io.github.blackrelaxoo.foyarr.core.auth

import io.github.blackrelaxoo.foyarr.core.auth.invite.Invitation
import io.github.blackrelaxoo.foyarr.core.auth.invite.InvitationLink
import io.github.blackrelaxoo.foyarr.core.auth.invite.ProxyHint
import io.github.blackrelaxoo.foyarr.core.network.ServerAddress
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class InvitationTest {
    private val page = "https://example.github.io/foyarr/invite/"
    private val invitation = Invitation(
        ServerAddress.parse("https://jellyfin.example.com/media")!!,
        serverName = "Sam's films & series",
        proxy = ProxyHint.CLOUDFLARE_ACCESS,
        expires = LocalDate.of(2026, 12, 27),
    )

    @Test
    fun `a link carries the address, name, proxy and end date after the hash, and is read back`() {
        val link = InvitationLink.create(page, invitation)
        assertEquals(
            "https://example.github.io/foyarr/invite/#v=1&s=https%3A%2F%2Fjellyfin.example.com%2Fmedia&n=Sam%27s%20films%20%26%20series&p=cf&e=2026-12-27",
            link,
        )
        // Nothing of the server before the hash: the page's host never sees it.
        assertFalse(link.substringBefore('#').contains("jellyfin"))
        assertEquals(invitation, InvitationLink.parse(link))
        val behindNetBird = invitation.copy(proxy = ProxyHint.NETBIRD)
        assertEquals(behindNetBird, InvitationLink.parse(InvitationLink.create(page, behindNetBird)))
        assertEquals(invitation, InvitationLink.parse("  " + link.substringAfter('#') + " "))
    }

    @Test
    fun `no name, no proxy, no end`() {
        val plain = Invitation(ServerAddress.parse("http://192.168.1.20:8096")!!)
        val link = InvitationLink.create(page, plain)
        assertEquals("$page#v=1&s=http%3A%2F%2F192.168.1.20%3A8096", link)
        assertEquals(plain, InvitationLink.parse(link))
    }

    @Test
    fun `a plain address or anything else is not an invitation`() {
        assertNull(InvitationLink.parse("jellyfin.example.com"))
        assertNull(InvitationLink.parse("https://jellyfin.example.com/web/#/home"))
        assertNull(InvitationLink.parse("$page#v=2&s=https%3A%2F%2Fjellyfin.example.com"))
        assertNull(InvitationLink.parse("$page#v=1&s=not%20an%20address"))
        assertNull(InvitationLink.parse("$page#v=1"))
    }

    @Test
    fun `an unknown proxy or a broken date do not stop the invitation`() {
        val parsed = InvitationLink.parse("$page#v=1&s=https%3A%2F%2Fjellyfin.example.com&p=new&e=soon")!!
        assertEquals(ProxyHint.NONE, parsed.proxy)
        assertNull(parsed.expires)
    }

    @Test
    fun `expired the day after its last day`() {
        assertFalse(invitation.expired(LocalDate.of(2026, 12, 27)))
        assertTrue(invitation.expired(LocalDate.of(2026, 12, 28)))
        assertFalse(invitation.copy(expires = null).expired(LocalDate.of(2099, 1, 1)))
    }

    @Test
    fun `the log form shows nothing of the server`() {
        assertFalse(invitation.toString().contains("example"))
        assertFalse(invitation.toString().contains("Sam"))
    }
}
