package io.github.blackrelaxoo.foyarr.core.network

import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLHandshakeException
import org.junit.Assert.assertEquals
import org.junit.Test

class UnreachableReasonTest {
    private fun reason(e: IOException) = ServerProbe.reasonFor(e)

    @Test
    fun `direct failures`() {
        assertEquals(UnreachableReason.TLS, reason(SSLHandshakeException("bad cert")))
        assertEquals(UnreachableReason.HOST_NOT_FOUND, reason(UnknownHostException()))
        assertEquals(UnreachableReason.TIMEOUT, reason(SocketTimeoutException()))
        assertEquals(UnreachableReason.CONNECTION_REFUSED, reason(ConnectException()))
        assertEquals(UnreachableReason.OTHER, reason(IOException("other")))
    }

    @Test
    fun `tls failure on one address wins over refused fallback address`() {
        // OkHttp: first route (IPv4) fails TLS, second route (IPv6) is refused.
        val last = ConnectException("::1 refused").apply { addSuppressed(SSLHandshakeException("bad cert")) }
        assertEquals(UnreachableReason.TLS, reason(last))
    }

    @Test
    fun `wrapped causes are inspected`() {
        assertEquals(UnreachableReason.TIMEOUT, reason(IOException("wrapper", SocketTimeoutException())))
    }
}
