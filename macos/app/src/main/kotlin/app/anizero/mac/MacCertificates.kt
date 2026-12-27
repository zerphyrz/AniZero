package app.anizero.mac

import java.io.File
import java.security.KeyStore
import java.util.Base64
import javax.net.ssl.TrustManagerFactory
import javax.net.ssl.X509TrustManager

/** The certificates that the app trusts, for the player, which has none of its own. */
object MacCertificates {
    fun write(file: File) {
        if (file.length() > 0) return
        val factory = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm())
        factory.init(null as KeyStore?)
        val encoder = Base64.getMimeEncoder(64, "\n".toByteArray())
        val text = factory.trustManagers.filterIsInstance<X509TrustManager>().flatMap { it.acceptedIssuers.toList() }
            .joinToString("") {
                "-----BEGIN CERTIFICATE-----\n${encoder.encodeToString(it.encoded)}\n-----END CERTIFICATE-----\n"
            }
        file.writeText(text)
    }
}
