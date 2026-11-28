package labs.hongducdev.magickit.core.adb

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.security.KeyPairGenerator
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate

class ShellCommandParsingTest {

    @Test
    fun `parse extracts exit code and trims output`() {
        val raw = "uid=2000(shell)\n${ShellExitParser.SENTINEL}0\n"
        val res = ShellExitParser.parse(raw)
        assertTrue(res.isSuccess)
        assertEquals(0, res.exitCode)
        assertEquals("uid=2000(shell)", res.output)
    }

    @Test
    fun `parse handles non-zero exit code`() {
        val raw = "Error: unknown package\n${ShellExitParser.SENTINEL}1\n"
        val res = ShellExitParser.parse(raw)
        assertEquals(1, res.exitCode)
        assertEquals("Error: unknown package", res.output)
    }

    @Test
    fun `buildSelfSignedX509Der produces valid X509 certificate`() {
        val kpg = KeyPairGenerator.getInstance("RSA")
        kpg.initialize(2048)
        val kp = kpg.generateKeyPair()
        val der = AdbKeyManager.buildSelfSignedX509Der(kp.public.encoded, kp.private)
        val cert = CertificateFactory.getInstance("X.509")
            .generateCertificate(ByteArrayInputStream(der)) as X509Certificate
        cert.verify(kp.public)
        assertTrue(cert.subjectX500Principal.name.contains("CN=MagicKit"))
    }
}
