package labs.hongducdev.magickit.core.adb

import android.content.Context
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.math.BigInteger
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.PrivateKey
import java.security.SecureRandom
import java.security.Signature
import java.security.cert.Certificate
import java.security.cert.CertificateFactory
import java.security.spec.PKCS8EncodedKeySpec
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * Generates and persists a software 2048-bit RSA keypair and self-signed X.509 certificate
 * in app-private storage so libadb-android can access raw RSA key material without BouncyCastle.
 */
class AdbKeyManager(context: Context) {
    private val keyFile = File(context.filesDir, "magickit_adb.pk8")
    private val certFile = File(context.filesDir, "magickit_adb.der")

    @Volatile
    private var cachedKey: PrivateKey? = null

    @Volatile
    private var cachedCert: Certificate? = null

    @Synchronized
    fun getOrCreate(): Pair<PrivateKey, Certificate> {
        val k = cachedKey
        val c = cachedCert
        if (k != null && c != null) return k to c

        if (keyFile.exists() && certFile.exists()) {
            runCatching {
                val kf = KeyFactory.getInstance("RSA")
                val loadedKey = kf.generatePrivate(PKCS8EncodedKeySpec(keyFile.readBytes()))
                val cf = CertificateFactory.getInstance("X.509")
                val loadedCert = cf.generateCertificate(ByteArrayInputStream(certFile.readBytes()))
                cachedKey = loadedKey
                cachedCert = loadedCert
                return loadedKey to loadedCert
            }
        }

        val kpg = KeyPairGenerator.getInstance("RSA")
        kpg.initialize(2048, SecureRandom())
        val pair = kpg.generateKeyPair()
        val certBytes = buildSelfSignedX509Der(pair.public.encoded, pair.private)
        val cf = CertificateFactory.getInstance("X.509")
        val cert = cf.generateCertificate(ByteArrayInputStream(certBytes))

        keyFile.writeBytes(pair.private.encoded)
        certFile.writeBytes(certBytes)
        cachedKey = pair.private
        cachedCert = cert
        return pair.private to cert
    }

    internal companion object {
        // Minimal X.509 v1 DER encoder signed with SHA256withRSA (OID 1.2.840.113549.1.1.11)
        fun buildSelfSignedX509Der(publicKeySpki: ByteArray, privateKey: PrivateKey): ByteArray {
            val sha256WithRsaAlgId = derSequence(
                derOid(intArrayOf(1, 2, 840, 113549, 1, 1, 11)),
                byteArrayOf(0x05, 0x00), // NULL
            )
            val dn = derSequence(
                derSet(
                    derSequence(
                        derOid(intArrayOf(2, 5, 4, 3)), // CN
                        derUtf8String("MagicKit"),
                    ),
                ),
            )
            val now = System.currentTimeMillis()
            val notBefore = derUtcTime(Date(now - 86_400_000L))
            val notAfter = derGeneralizedTime(Date(now + 10L * 365 * 86_400_000L))
            val validity = derSequence(notBefore, notAfter)

            val serial = BigInteger(63, SecureRandom()).abs().max(BigInteger.ONE)
            val tbsCert = derSequence(
                derInteger(serial),
                sha256WithRsaAlgId,
                dn, // issuer
                validity,
                dn, // subject
                publicKeySpki, // SubjectPublicKeyInfo already DER-encoded
            )

            val sig = Signature.getInstance("SHA256withRSA")
            sig.initSign(privateKey)
            sig.update(tbsCert)
            val signatureBytes = sig.sign()

            return derSequence(
                tbsCert,
                sha256WithRsaAlgId,
                derBitString(signatureBytes),
            )
        }

        private fun derTag(tag: Int, content: ByteArray): ByteArray {
            val out = ByteArrayOutputStream()
            out.write(tag)
            val len = content.size
            when {
                len < 128 -> out.write(len)
                len < 256 -> {
                    out.write(0x81)
                    out.write(len)
                }
                len < 65536 -> {
                    out.write(0x82)
                    out.write(len shr 8)
                    out.write(len and 0xFF)
                }
                else -> {
                    out.write(0x83)
                    out.write(len shr 16)
                    out.write((len shr 8) and 0xFF)
                    out.write(len and 0xFF)
                }
            }
            out.write(content)
            return out.toByteArray()
        }

        private fun derSequence(vararg elements: ByteArray): ByteArray {
            val out = ByteArrayOutputStream()
            elements.forEach { out.write(it) }
            return derTag(0x30, out.toByteArray())
        }

        private fun derSet(vararg elements: ByteArray): ByteArray {
            val out = ByteArrayOutputStream()
            elements.forEach { out.write(it) }
            return derTag(0x31, out.toByteArray())
        }

        private fun derInteger(value: BigInteger): ByteArray = derTag(0x02, value.toByteArray())

        private fun derBitString(bytes: ByteArray): ByteArray {
            val padded = ByteArray(bytes.size + 1)
            padded[0] = 0x00 // 0 unused bits
            System.arraycopy(bytes, 0, padded, 1, bytes.size)
            return derTag(0x03, padded)
        }

        private fun derUtf8String(value: String): ByteArray = derTag(0x0C, value.toByteArray(Charsets.UTF_8))

        private fun derUtcTime(date: Date): ByteArray {
            val fmt = SimpleDateFormat("yyMMddHHmmss'Z'", Locale.US).apply {
                timeZone = TimeZone.getTimeZone("UTC")
            }
            return derTag(0x17, fmt.format(date).toByteArray(Charsets.US_ASCII))
        }

        private fun derGeneralizedTime(date: Date): ByteArray {
            val fmt = SimpleDateFormat("yyyyMMddHHmmss'Z'", Locale.US).apply {
                timeZone = TimeZone.getTimeZone("UTC")
            }
            return derTag(0x18, fmt.format(date).toByteArray(Charsets.US_ASCII))
        }

        private fun derOid(nodes: IntArray): ByteArray {
            val out = ByteArrayOutputStream()
            out.write(nodes[0] * 40 + nodes[1])
            for (i in 2 until nodes.size) {
                var v = nodes[i]
                val buf = ByteArray(5)
                var pos = 4
                buf[pos] = (v and 0x7F).toByte()
                v = v ushr 7
                while (v > 0) {
                    buf[--pos] = ((v and 0x7F) or 0x80).toByte()
                    v = v ushr 7
                }
                out.write(buf, pos, 5 - pos)
            }
            return derTag(0x06, out.toByteArray())
        }
    }
}
