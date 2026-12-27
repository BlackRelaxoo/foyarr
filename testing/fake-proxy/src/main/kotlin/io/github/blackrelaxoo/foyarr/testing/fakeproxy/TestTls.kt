package io.github.blackrelaxoo.foyarr.testing.fakeproxy

import okhttp3.tls.HandshakeCertificates
import okhttp3.tls.HeldCertificate

/** One test CA and one server certificate valid for both test host names. */
object TestTls {
    val root: HeldCertificate = HeldCertificate.Builder().certificateAuthority(0).commonName("Foyarr Test CA").build()
    private val serverCert = HeldCertificate.Builder()
        .signedBy(root)
        .commonName("localhost")
        .addSubjectAlternativeName("localhost")
        .addSubjectAlternativeName("127.0.0.1")
        .build()
    val server: HandshakeCertificates = HandshakeCertificates.Builder().heldCertificate(serverCert).build()
    val client: HandshakeCertificates = HandshakeCertificates.Builder().addTrustedCertificate(root.certificate).build()

    /** SHA-256 of the server certificate, for the WebView test hook that accepts exactly this certificate. */
    val serverCertificateSha256: ByteArray =
        java.security.MessageDigest.getInstance("SHA-256").digest(serverCert.certificate.encoded)
}
