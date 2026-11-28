package labs.hongducdev.magickit.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.nio.file.Files

class AppUpdateManagerTest {

    private val manager = AppUpdateManager()
    private val validSha256 = "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855"

    @Test
    fun `parses valid update manifest with unknown keys and detects newer version`() {
        val raw = """
            {
              "schemaVersion": 1,
              "versionCode": 3,
              "versionName": "0.2.0",
              "apkUrl": "https://github.com/Hong-Duc-Dev-Labs/magickit/releases/download/v0.2.0/MagicKit-v0.2.0.apk",
              "sha256": "$validSha256",
              "fileSizeBytes": 12456789,
              "releasedAt": "2026-11-29T00:00:00Z",
              "changelog": "- Thêm màn hình Welcome cấp quyền\n- Hỗ trợ cập nhật từ GitHub",
              "futureField": "ignored"
            }
        """.trimIndent()

        val result = manager.parseAndEvaluateManifest(
            rawJson = raw,
            currentVersionCode = 2,
            currentVersionName = "0.1.1",
        )

        assertTrue(result is UpdateCheckResult.UpdateAvailable)
        val manifest = (result as UpdateCheckResult.UpdateAvailable).manifest
        assertEquals(3, manifest.versionCode)
        assertEquals("0.2.0", manifest.versionName)
        assertTrue(manifest.changelog.contains("GitHub"))
    }

    @Test
    fun `returns up to date when remote versionCode is equal or lower`() {
        val raw = """
            {
              "versionCode": 2,
              "versionName": "0.1.1",
              "apkUrl": "https://github.com/Hong-Duc-Dev-Labs/magickit/releases/download/v0.1.1/MagicKit-v0.1.1.apk",
              "sha256": "$validSha256"
            }
        """.trimIndent()

        assertTrue(manager.parseAndEvaluateManifest(raw, 2, "0.1.1") is UpdateCheckResult.UpToDate)
        assertTrue(manager.parseAndEvaluateManifest(raw, 5, "0.2.0") is UpdateCheckResult.UpToDate)
    }

    @Test
    fun `parses GitHub Releases API response and extracts apk asset and sha256 digest`() {
        val raw = """
            {
              "tag_name": "v0.2.0",
              "published_at": "2026-11-29T00:00:00Z",
              "body": "- Sửa lỗi Quick Share",
              "assets": [
                {
                  "name": "SHA256SUMS.txt",
                  "size": 128,
                  "browser_download_url": "https://github.com/Hong-Duc-Dev-Labs/magickit/releases/download/v0.2.0/SHA256SUMS.txt"
                },
                {
                  "name": "MagicKit-v0.2.0.apk",
                  "size": 15000000,
                  "digest": "sha256:$validSha256",
                  "browser_download_url": "https://github.com/Hong-Duc-Dev-Labs/magickit/releases/download/v0.2.0/MagicKit-v0.2.0.apk"
                }
              ]
            }
        """.trimIndent()

        val result = manager.parseAndEvaluateGitHubRelease(raw, currentVersionName = "0.1.1")
        assertTrue(result is UpdateCheckResult.UpdateAvailable)
        val manifest = (result as UpdateCheckResult.UpdateAvailable).manifest
        assertEquals("0.2.0", manifest.versionName)
        assertEquals(validSha256, manifest.sha256)
        assertEquals(15000000L, manifest.fileSizeBytes)

        val sameVersion = manager.parseAndEvaluateGitHubRelease(raw, currentVersionName = "0.2.0")
        assertTrue(sameVersion is UpdateCheckResult.UpToDate)
    }

    @Test
    fun `rejects untrusted host or non-https urls`() {
        assertFalse(AppUpdateManager.isTrustedHttpsUrl("http://github.com/Hong-Duc-Dev-Labs/magickit/releases/download/v1/app.apk"))
        assertFalse(AppUpdateManager.isTrustedHttpsUrl("https://evil.example.com/MagicKit.apk"))
        assertFalse(AppUpdateManager.isTrustedHttpsUrl("https://github.com/other-org/other-repo/releases/download/v1/app.apk"))
        assertFalse(AppUpdateManager.isTrustedHttpsUrl("https://api.github.com/repos/other-org/other-repo/releases/latest"))

        assertTrue(AppUpdateManager.isTrustedHttpsUrl("https://github.com/Hong-Duc-Dev-Labs/magickit/releases/latest/download/update.json"))
        assertTrue(AppUpdateManager.isTrustedHttpsUrl("https://api.github.com/repos/Hong-Duc-Dev-Labs/magickit/releases/latest"))
        assertTrue(AppUpdateManager.isTrustedHttpsUrl("https://objects.githubusercontent.com/github-production-release-asset/foo.apk"))
        assertTrue(AppUpdateManager.isTrustedHttpsUrl("https://release-assets.githubusercontent.com/github-production-release-asset/foo.apk"))
    }

    @Test
    fun `round-trips manifest serialization and sanitizes target apk filename`() {
        val manifest = AppUpdateManifest(
            versionCode = 3,
            versionName = "../0.2.0/evil",
            apkUrl = "https://github.com/Hong-Duc-Dev-Labs/magickit/releases/download/v0.2.0/MagicKit.apk",
            sha256 = validSha256,
            fileSizeBytes = 12345L,
            changelog = "Test",
        )
        val encoded = manager.encodeManifest(manifest)
        val decoded = manager.decodeManifestOrNull(encoded)
        assertNotNull(decoded)
        assertEquals(manifest.versionCode, decoded!!.versionCode)
        assertEquals(manifest.versionName, decoded.versionName)

        val tempDir = Files.createTempDirectory("magickit-update-test").toFile()
        try {
            val resolved = AppUpdateManager.resolveTargetApkFile(tempDir, manifest.versionName)
            assertNotNull(resolved)
            assertEquals(tempDir.canonicalPath, resolved!!.parentFile?.canonicalPath)
            assertFalse(resolved.name.contains("/"))
            assertFalse(resolved.name.contains("\\"))
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun `rejects malformed sha256 or corrupt json and computes exact sha256`() {
        val badHash = AppUpdateManifest(
            versionCode = 3,
            versionName = "0.2.0",
            apkUrl = "https://github.com/Hong-Duc-Dev-Labs/magickit/releases/download/v0.2.0/MagicKit.apk",
            sha256 = "not-valid",
        )
        assertNotNull(AppUpdateManager.validateManifest(badHash, requireSha256 = true))
        assertNull(AppUpdateManager.validateManifest(badHash.copy(sha256 = validSha256), requireSha256 = true))

        assertTrue(manager.parseAndEvaluateManifest("{broken", 2, "0.1.1") is UpdateCheckResult.Error)

        val emptyDigest = AppUpdateManager.computeSha256(ByteArrayInputStream(ByteArray(0)))
        assertEquals(validSha256, emptyDigest)
    }

    @Test
    fun `compares semver strings accurately`() {
        assertTrue(AppUpdateManager.compareSemver("0.2.0", "0.1.1") > 0)
        assertTrue(AppUpdateManager.compareSemver("v1.0.0", "0.9.9") > 0)
        assertEquals(0, AppUpdateManager.compareSemver("v0.1.1", "0.1.1"))
        assertTrue(AppUpdateManager.compareSemver("0.1.0", "0.1.1") < 0)
    }
}
