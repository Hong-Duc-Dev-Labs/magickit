package labs.hongducdev.magickit.update

import android.content.Context
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.job
import kotlinx.coroutines.withContext
import labs.hongducdev.magickit.BuildConfig
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.security.MessageDigest
import java.util.Locale

class AppUpdateManager {

    suspend fun checkForUpdate(
        manifestUrl: String = BuildConfig.UPDATE_MANIFEST_URL,
        releasesApiUrl: String = BuildConfig.GITHUB_RELEASES_API_URL,
        currentVersionCode: Int = BuildConfig.VERSION_CODE,
        currentVersionName: String = BuildConfig.VERSION_NAME,
    ): UpdateCheckResult = withContext(Dispatchers.IO) {
        if (!isTrustedHttpsUrl(manifestUrl) || !isTrustedHttpsUrl(releasesApiUrl)) {
            return@withContext UpdateCheckResult.Error("Địa chỉ kiểm tra cập nhật không hợp lệ.")
        }

        // 1) Try update.json from latest GitHub release first (includes versionCode + sha256)
        val manifestOutcome = runCatching {
            fetchTextWithTrustedRedirects(
                urlString = manifestUrl,
                acceptHeader = "application/json",
                userAgent = "MagicKit/$currentVersionName",
            )
        }
        val manifestResp = manifestOutcome.getOrElse { err ->
            if (err is CancellationException) throw err
            return@withContext UpdateCheckResult.Error(
                err.message?.takeIf { it.isNotBlank() } ?: "Lỗi kết nối khi kiểm tra cập nhật.",
            )
        }

        if (manifestResp.code in 200..299 && manifestResp.body.isNotBlank()) {
            return@withContext parseAndEvaluateManifest(
                rawJson = manifestResp.body,
                currentVersionCode = currentVersionCode,
                currentVersionName = currentVersionName,
            )
        }

        // 2) Fallback to GitHub Releases API when update.json is not published yet (404)
        if (manifestResp.code != HttpURLConnection.HTTP_NOT_FOUND) {
            return@withContext UpdateCheckResult.Error("Không thể kiểm tra cập nhật (HTTP ${manifestResp.code}).")
        }

        val apiOutcome = runCatching {
            fetchTextWithTrustedRedirects(
                urlString = releasesApiUrl,
                acceptHeader = "application/vnd.github+json",
                userAgent = "MagicKit/$currentVersionName",
            )
        }
        val apiResp = apiOutcome.getOrElse { err ->
            if (err is CancellationException) throw err
            return@withContext UpdateCheckResult.Error(
                err.message?.takeIf { it.isNotBlank() } ?: "Lỗi kết nối tới GitHub Releases.",
            )
        }

        when (apiResp.code) {
            in 200..299 -> parseAndEvaluateGitHubRelease(
                rawJson = apiResp.body,
                currentVersionName = currentVersionName,
            )
            HttpURLConnection.HTTP_NOT_FOUND -> UpdateCheckResult.UpToDate(currentVersionName)
            else -> UpdateCheckResult.Error("Không thể kiểm tra bản phát hành GitHub (HTTP ${apiResp.code}).")
        }
    }

    fun parseAndEvaluateManifest(
        rawJson: String,
        currentVersionCode: Int,
        currentVersionName: String,
    ): UpdateCheckResult {
        val manifest = runCatching { parseManifestJson(rawJson) }.getOrElse {
            return UpdateCheckResult.Error("Không thể đọc định dạng update.json.")
        }

        val validationError = validateManifest(manifest, requireSha256 = true)
        if (validationError != null) {
            return UpdateCheckResult.Error(validationError)
        }

        val isNewer = if (manifest.versionCode > 0) {
            manifest.versionCode > currentVersionCode
        } else {
            compareSemver(manifest.versionName, currentVersionName) > 0
        }
        return if (isNewer) {
            UpdateCheckResult.UpdateAvailable(manifest)
        } else {
            UpdateCheckResult.UpToDate(currentVersionName)
        }
    }

    fun parseAndEvaluateGitHubRelease(
        rawJson: String,
        currentVersionName: String,
    ): UpdateCheckResult {
        val obj = runCatching { JSONObject(rawJson) }.getOrElse {
            return UpdateCheckResult.Error("Không thể đọc phản hồi GitHub Releases.")
        }

        val tagName = obj.optString("tag_name").trim()
        val versionName = tagName.removePrefix("v").removePrefix("V").trim()
        if (versionName.isBlank()) {
            return UpdateCheckResult.Error("Bản phát hành GitHub thiếu tên phiên bản.")
        }

        val assets = obj.optJSONArray("assets")
        var apkUrl = ""
        var fileSizeBytes = 0L
        var sha256 = ""
        if (assets != null) {
            for (i in 0 until assets.length()) {
                val asset = assets.optJSONObject(i) ?: continue
                val name = asset.optString("name")
                val downloadUrl = asset.optString("browser_download_url")
                if (name.endsWith(".apk", ignoreCase = true) && downloadUrl.isNotBlank()) {
                    apkUrl = downloadUrl
                    fileSizeBytes = asset.optLong("size", 0L)
                    val digest = asset.optString("digest").trim()
                    if (digest.startsWith("sha256:", ignoreCase = true)) {
                        val candidate = digest.substringAfter(':').trim()
                        if (SHA256_REGEX.matches(candidate)) sha256 = candidate
                    }
                    break
                }
            }
        }

        if (apkUrl.isBlank()) {
            return UpdateCheckResult.Error("Bản phát hành v$versionName trên GitHub chưa có tệp APK.")
        }

        val manifest = AppUpdateManifest(
            schemaVersion = 1,
            versionCode = 0,
            versionName = versionName,
            apkUrl = apkUrl,
            sha256 = sha256,
            fileSizeBytes = fileSizeBytes,
            releasedAt = obj.optString("published_at"),
            changelog = obj.optString("body"),
        )
        val validationError = validateManifest(manifest, requireSha256 = false)
        if (validationError != null) {
            return UpdateCheckResult.Error(validationError)
        }

        return if (compareSemver(manifest.versionName, currentVersionName) > 0) {
            UpdateCheckResult.UpdateAvailable(manifest)
        } else {
            UpdateCheckResult.UpToDate(currentVersionName)
        }
    }

    fun encodeManifest(manifest: AppUpdateManifest): String = JSONObject().apply {
        put("schemaVersion", manifest.schemaVersion)
        put("versionCode", manifest.versionCode)
        put("versionName", manifest.versionName)
        put("apkUrl", manifest.apkUrl)
        put("sha256", manifest.sha256)
        put("fileSizeBytes", manifest.fileSizeBytes)
        put("releasedAt", manifest.releasedAt)
        put("changelog", manifest.changelog)
    }.toString()

    fun decodeManifestOrNull(rawJson: String): AppUpdateManifest? =
        rawJson.takeIf { it.isNotBlank() }?.let {
            runCatching { parseManifestJson(it) }
                .getOrNull()
                ?.takeIf { manifest -> validateManifest(manifest, requireSha256 = false) == null }
        }

    suspend fun findVerifiedCachedApk(
        context: Context,
        manifest: AppUpdateManifest,
    ): File? = withContext(Dispatchers.IO) {
        if (validateManifest(manifest, requireSha256 = false) != null) return@withContext null
        val updatesDir = File(context.cacheDir, UPDATES_DIR_NAME)
        val targetFile = resolveTargetApkFile(updatesDir, manifest.versionName) ?: return@withContext null
        if (!targetFile.isFile || targetFile.length() <= 0L || targetFile.length() > MAX_APK_SIZE_BYTES) {
            return@withContext null
        }
        val expectedSha = manifest.sha256.trim()
        if (expectedSha.isNotEmpty()) {
            val actualSha = runCatching {
                targetFile.inputStream().use { computeSha256(it) }
            }.getOrNull() ?: return@withContext null
            return@withContext if (actualSha.equals(expectedSha, ignoreCase = true)) targetFile else null
        }
        if (manifest.fileSizeBytes > 0L && targetFile.length() != manifest.fileSizeBytes) {
            return@withContext null
        }
        targetFile
    }

    fun downloadAndVerifyApk(
        context: Context,
        manifest: AppUpdateManifest,
    ): Flow<ApkDownloadState> = flow {
        val validationError = validateManifest(manifest, requireSha256 = false)
        if (validationError != null) {
            emit(ApkDownloadState.Failed(validationError))
            return@flow
        }

        val updatesDir = File(context.cacheDir, UPDATES_DIR_NAME).apply { mkdirs() }
        cleanupOldUpdates(updatesDir)

        val targetFile = resolveTargetApkFile(updatesDir, manifest.versionName)
        if (targetFile == null) {
            emit(ApkDownloadState.Failed("Đường dẫn lưu tệp cập nhật không hợp lệ."))
            return@flow
        }
        val partFile = File.createTempFile("MagicKit-", ".part", updatesDir)
        var activeConnection: HttpURLConnection? = null
        val completionHandle = currentCoroutineContext().job.invokeOnCompletion { cause ->
            if (cause is CancellationException) {
                activeConnection?.disconnect()
            }
        }

        var completed = false
        try {
            val conn = openTrustedConnection(
                urlString = manifest.apkUrl,
                acceptHeader = "application/vnd.android.package-archive, application/octet-stream, */*",
                userAgent = "MagicKit/${BuildConfig.VERSION_NAME}",
            )
            activeConnection = conn

            val statusCode = conn.responseCode
            if (statusCode !in 200..299) {
                emit(ApkDownloadState.Failed("Không thể tải tệp APK (HTTP $statusCode)."))
                return@flow
            }

            val contentLength = conn.contentLengthLong
            if (contentLength > MAX_APK_SIZE_BYTES) {
                emit(ApkDownloadState.Failed("Tệp APK vượt quá giới hạn dung lượng cho phép."))
                return@flow
            }

            val totalBytes = contentLength.takeIf { it > 0L } ?: manifest.fileSizeBytes
            emit(ApkDownloadState.Downloading(bytesRead = 0L, totalBytes = totalBytes))

            val digest = MessageDigest.getInstance("SHA-256")
            val buffer = ByteArray(16 * 1024)
            var bytesReadTotal = 0L
            var lastEmitAt = 0L

            conn.inputStream.use { input ->
                partFile.outputStream().use { output ->
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val count = input.read(buffer)
                        if (count < 0) break
                        bytesReadTotal += count
                        if (bytesReadTotal > MAX_APK_SIZE_BYTES) {
                            emit(ApkDownloadState.Failed("Tệp APK vượt quá giới hạn dung lượng cho phép."))
                            return@flow
                        }
                        output.write(buffer, 0, count)
                        digest.update(buffer, 0, count)

                        val now = System.currentTimeMillis()
                        if (now - lastEmitAt >= 120L || (totalBytes > 0L && bytesReadTotal >= totalBytes)) {
                            lastEmitAt = now
                            emit(ApkDownloadState.Downloading(bytesRead = bytesReadTotal, totalBytes = totalBytes))
                        }
                    }
                }
            }

            val expectedSha = manifest.sha256.trim()
            if (expectedSha.isNotEmpty()) {
                emit(ApkDownloadState.Verifying)
                val actualSha256 = digest.digest().toHexString()
                if (!actualSha256.equals(expectedSha, ignoreCase = true)) {
                    partFile.delete()
                    emit(ApkDownloadState.Failed("Tệp tải về không khớp mã kiểm tra SHA-256. Vui lòng thử lại."))
                    return@flow
                }
            }

            if (targetFile.exists()) {
                targetFile.delete()
            }
            if (!partFile.renameTo(targetFile)) {
                partFile.copyTo(targetFile, overwrite = true)
                partFile.delete()
            }
            completed = true
            emit(ApkDownloadState.ReadyToInstall(apkFile = targetFile, manifest = manifest))
        } catch (e: CancellationException) {
            activeConnection?.disconnect()
            throw e
        } catch (t: Throwable) {
            emit(
                ApkDownloadState.Failed(
                    t.message?.takeIf { it.isNotBlank() } ?: "Lỗi tải bản cập nhật.",
                ),
            )
        } finally {
            completionHandle.dispose()
            activeConnection?.disconnect()
            if (!completed) {
                partFile.delete()
            }
        }
    }.flowOn(Dispatchers.IO)

    private data class HttpTextResponse(val code: Int, val body: String)

    private suspend fun fetchTextWithTrustedRedirects(
        urlString: String,
        acceptHeader: String,
        userAgent: String,
    ): HttpTextResponse {
        var activeConnection: HttpURLConnection? = null
        val completionHandle = currentCoroutineContext().job.invokeOnCompletion { cause ->
            if (cause is CancellationException) {
                activeConnection?.disconnect()
            }
        }
        return try {
            val conn = openTrustedConnection(urlString, acceptHeader, userAgent)
            activeConnection = conn
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val body = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            HttpTextResponse(code = code, body = body)
        } finally {
            completionHandle.dispose()
            activeConnection?.disconnect()
        }
    }

    private fun openTrustedConnection(
        urlString: String,
        acceptHeader: String,
        userAgent: String,
    ): HttpURLConnection {
        var currentUrl = urlString
        repeat(MAX_REDIRECTS + 1) {
            if (!isTrustedHttpsUrl(currentUrl)) {
                throw IOException("Nguồn cập nhật chuyển hướng tới tên miền không đáng tin cậy.")
            }
            val conn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                requestMethod = "GET"
                setRequestProperty("Cache-Control", "no-cache")
                setRequestProperty("Accept", acceptHeader)
                setRequestProperty("User-Agent", userAgent)
            }
            val code = conn.responseCode
            if (code in REDIRECT_CODES) {
                val location = conn.getHeaderField("Location")
                conn.disconnect()
                if (location.isNullOrBlank()) {
                    throw IOException("Chuyển hướng tải cập nhật không hợp lệ.")
                }
                currentUrl = URI(currentUrl).resolve(location).toString()
            } else {
                return conn
            }
        }
        throw IOException("Quá nhiều lượt chuyển hướng khi tải cập nhật.")
    }

    private fun parseManifestJson(rawJson: String): AppUpdateManifest {
        val obj = JSONObject(rawJson)
        return AppUpdateManifest(
            schemaVersion = obj.optInt("schemaVersion", 1),
            versionCode = obj.optInt("versionCode", 0),
            versionName = obj.optString("versionName", "").trim(),
            apkUrl = obj.optString("apkUrl", "").trim(),
            sha256 = obj.optString("sha256", "").trim(),
            fileSizeBytes = obj.optLong("fileSizeBytes", 0L),
            releasedAt = obj.optString("releasedAt", "").trim(),
            changelog = obj.optString("changelog", ""),
        )
    }

    companion object {
        const val UPDATES_DIR_NAME = "updates"
        const val SILENT_CHECK_INTERVAL_MS = 24L * 60L * 60L * 1000L
        const val MAX_APK_SIZE_BYTES = 150L * 1024L * 1024L

        private const val CONNECT_TIMEOUT_MS = 15_000
        private const val READ_TIMEOUT_MS = 30_000
        private const val MAX_REDIRECTS = 5
        private const val TRUSTED_GITHUB_PREFIX = "/Hong-Duc-Dev-Labs/magickit/"
        private const val TRUSTED_GITHUB_API_PREFIX = "/repos/Hong-Duc-Dev-Labs/magickit/"
        private val REDIRECT_CODES = setOf(301, 302, 303, 307, 308)
        private val SHA256_REGEX = Regex("^[0-9a-fA-F]{64}$")
        private val TRUSTED_ASSET_HOSTS = setOf(
            "objects.githubusercontent.com",
            "release-assets.githubusercontent.com",
        )

        fun isTrustedHttpsUrl(url: String): Boolean {
            val uri = runCatching { URI(url.trim()) }.getOrNull() ?: return false
            if (!"https".equals(uri.scheme, ignoreCase = true)) return false
            if (!uri.userInfo.isNullOrEmpty()) return false
            if (uri.port != -1 && uri.port != 443) return false
            val host = uri.host?.lowercase(Locale.US) ?: return false
            val path = uri.rawPath.orEmpty()
            return when (host) {
                "github.com" -> path.startsWith(TRUSTED_GITHUB_PREFIX)
                "api.github.com" -> path.startsWith(TRUSTED_GITHUB_API_PREFIX)
                in TRUSTED_ASSET_HOSTS -> true
                else -> false
            }
        }

        fun validateManifest(manifest: AppUpdateManifest, requireSha256: Boolean = true): String? {
            if (manifest.versionCode < 0) return "Mã phiên bản không hợp lệ."
            if (requireSha256 && manifest.versionCode <= 0) return "Mã phiên bản không hợp lệ."
            if (manifest.versionName.isBlank()) return "Tên phiên bản không hợp lệ."
            if (!isTrustedHttpsUrl(manifest.apkUrl)) {
                return "Đường dẫn tải APK không thuộc máy chủ tin cậy."
            }
            val sha = manifest.sha256.trim()
            if (requireSha256 && !SHA256_REGEX.matches(sha)) {
                return "Thiếu hoặc sai định dạng mã kiểm tra SHA-256."
            }
            if (!requireSha256 && sha.isNotEmpty() && !SHA256_REGEX.matches(sha)) {
                return "Sai định dạng mã kiểm tra SHA-256."
            }
            return null
        }

        fun compareSemver(remote: String, current: String): Int {
            fun parse(v: String): List<Int> =
                v.trim()
                    .removePrefix("v")
                    .removePrefix("V")
                    .substringBefore('-')
                    .substringBefore('+')
                    .split('.')
                    .map { it.toIntOrNull() ?: 0 }

            val a = parse(remote)
            val b = parse(current)
            val maxLen = maxOf(a.size, b.size)
            for (i in 0 until maxLen) {
                val ai = a.getOrElse(i) { 0 }
                val bi = b.getOrElse(i) { 0 }
                if (ai != bi) return ai.compareTo(bi)
            }
            return 0
        }

        fun resolveTargetApkFile(updatesDir: File, versionName: String): File? {
            val safeVersion = versionName.replace(Regex("[^A-Za-z0-9._-]"), "_")
            val candidate = File(updatesDir, "MagicKit-v$safeVersion.apk")
            val dirCanonical = runCatching { updatesDir.canonicalPath }.getOrNull() ?: return null
            val fileCanonical = runCatching { candidate.canonicalPath }.getOrNull() ?: return null
            return if (fileCanonical.startsWith(dirCanonical + File.separator)) candidate else null
        }

        fun computeSha256(input: InputStream): String {
            val digest = MessageDigest.getInstance("SHA-256")
            val buffer = ByteArray(16 * 1024)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                digest.update(buffer, 0, read)
            }
            return digest.digest().toHexString()
        }

        fun cleanupOldUpdates(updatesDir: File) {
            updatesDir.listFiles()?.forEach { file ->
                if (file.isFile && (file.name.endsWith(".apk") || file.name.endsWith(".part"))) {
                    file.delete()
                }
            }
        }

        fun formatByteSize(bytes: Long): String {
            if (bytes <= 0L) return ""
            val mb = bytes / (1024.0 * 1024.0)
            return if (mb >= 1.0) {
                String.format(Locale.US, "%.1f MB", mb)
            } else {
                String.format(Locale.US, "%.0f KB", bytes / 1024.0)
            }
        }

        private fun ByteArray.toHexString(): String =
            joinToString(separator = "") { byte -> "%02x".format(byte) }
    }
}
