package labs.hongducdev.magickit.update

import java.io.File

data class AppUpdateManifest(
    val schemaVersion: Int = 1,
    val versionCode: Int = 0,
    val versionName: String,
    val apkUrl: String,
    val sha256: String = "",
    val fileSizeBytes: Long = 0L,
    val releasedAt: String = "",
    val changelog: String = "",
)

sealed interface UpdateCheckResult {
    data class UpdateAvailable(val manifest: AppUpdateManifest) : UpdateCheckResult
    data class UpToDate(val currentVersionName: String) : UpdateCheckResult
    data class Error(val message: String) : UpdateCheckResult
}

sealed interface ApkDownloadState {
    data object Idle : ApkDownloadState
    data class Downloading(val bytesRead: Long, val totalBytes: Long) : ApkDownloadState {
        val progress: Float?
            get() = if (totalBytes > 0L) (bytesRead.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else null
    }
    data object Verifying : ApkDownloadState
    data class ReadyToInstall(val apkFile: File, val manifest: AppUpdateManifest) : ApkDownloadState
    data class Failed(val message: String) : ApkDownloadState
}
