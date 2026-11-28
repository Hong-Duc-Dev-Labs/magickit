package labs.hongducdev.magickit.utils

import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.core.content.ContextCompat
import labs.hongducdev.magickit.core.quickshare.QuickSharePermissions
import labs.hongducdev.magickit.update.ApkInstaller

data class AppPermissionSnapshot(
    val hasOverlayPermission: Boolean = false,
    val hasNotificationPermission: Boolean = false,
    val isIgnoringBatteryOptimizations: Boolean = false,
    val hasAudioPermission: Boolean = false,
    val hasQuickSharePermissions: Boolean = false,
    val canInstallPackages: Boolean = false,
    val isHonorOrHuaweiDevice: Boolean = false,
) {
    fun readinessSummary(magicOsLaunchConfirmed: Boolean): PermissionReadinessSummary {
        var granted = 0
        var total = 6
        if (hasOverlayPermission) granted++
        if (hasNotificationPermission) granted++
        if (isIgnoringBatteryOptimizations) granted++
        if (hasAudioPermission) granted++
        if (hasQuickSharePermissions) granted++
        if (canInstallPackages) granted++

        if (isHonorOrHuaweiDevice) {
            total++
            if (magicOsLaunchConfirmed) granted++
        }

        val isCoreReady = hasOverlayPermission && hasNotificationPermission && isIgnoringBatteryOptimizations
        return PermissionReadinessSummary(
            completedCount = granted,
            totalCount = total,
            isCoreReady = isCoreReady,
            isFullyReady = granted >= total,
        )
    }
}

data class PermissionReadinessSummary(
    val completedCount: Int,
    val totalCount: Int,
    val isCoreReady: Boolean,
    val isFullyReady: Boolean,
)

object PermissionAndPowerHelper {

    fun readSnapshot(context: Context): AppPermissionSnapshot =
        AppPermissionSnapshot(
            hasOverlayPermission = Settings.canDrawOverlays(context),
            hasNotificationPermission = hasNotificationPermission(context),
            isIgnoringBatteryOptimizations = isIgnoringBatteryOptimizations(context),
            hasAudioPermission = hasAudioPermission(context),
            hasQuickSharePermissions = QuickSharePermissions.missingPermissions(context).isEmpty(),
            canInstallPackages = ApkInstaller.canInstallPackages(context),
            isHonorOrHuaweiDevice = isHonorOrHuaweiDevice(),
        )

    fun hasNotificationPermission(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return true
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.POST_NOTIFICATIONS,
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun hasAudioPermission(context: Context): Boolean =
        ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO,
        ) == PackageManager.PERMISSION_GRANTED

    fun isIgnoringBatteryOptimizations(context: Context): Boolean {
        val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return false
        return pm.isIgnoringBatteryOptimizations(context.packageName)
    }

    fun isHonorOrHuaweiDevice(): Boolean =
        isHonorOrHuaweiBrand(Build.MANUFACTURER, Build.BRAND)

    internal fun isHonorOrHuaweiBrand(manufacturer: String?, brand: String?): Boolean {
        val combined = "${manufacturer.orEmpty()} ${brand.orEmpty()}".lowercase()
        return combined.contains("honor") || combined.contains("huawei")
    }

    fun openOverlayPermissionSettings(context: Context) {
        val intent = Intent(
            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
            Uri.parse("package:${context.packageName}"),
        ).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (!tryStartActivity(context, intent)) {
            openAppDetailsSettings(context)
        }
    }

    fun openNotificationSettings(context: Context) {
        val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
            putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (!tryStartActivity(context, intent)) {
            openAppDetailsSettings(context)
        }
    }

    fun openBatteryOptimizationSettings(context: Context) {
        val directRequest = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
            data = Uri.parse("package:${context.packageName}")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (tryStartActivity(context, directRequest)) return

        val listIntent = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (tryStartActivity(context, listIntent)) return

        openAppDetailsSettings(context)
    }

    fun openHonorAppLaunchSettings(context: Context): Boolean {
        val pkg = context.packageName
        val honorIntents = listOf(
            Intent().setComponent(
                ComponentName(
                    "com.hihonor.systemmanager",
                    "com.hihonor.systemmanager.startupmgr.ui.StartupNormalAppListActivity",
                ),
            ),
            Intent().setComponent(
                ComponentName(
                    "com.hihonor.systemmanager",
                    "com.hihonor.systemmanager.appcontrol.activity.StartupAppControlActivity",
                ),
            ),
            Intent().setComponent(
                ComponentName(
                    "com.hihonor.systemmanager",
                    "com.hihonor.systemmanager.optimize.process.ProtectActivity",
                ),
            ),
            Intent().setComponent(
                ComponentName(
                    "com.huawei.systemmanager",
                    "com.huawei.systemmanager.startupmgr.ui.StartupNormalAppListActivity",
                ),
            ),
            Intent().setComponent(
                ComponentName(
                    "com.huawei.systemmanager",
                    "com.huawei.systemmanager.optimize.process.ProtectActivity",
                ),
            ),
        )

        for (intent in honorIntents) {
            intent.putExtra("packageName", pkg)
            intent.putExtra("packagename", pkg)
            intent.putExtra("extra_pkgname", pkg)
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (tryStartActivity(context, intent)) return true
        }
        openAppDetailsSettings(context)
        return false
    }

    fun openAppDetailsSettings(context: Context) {
        val fallback = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.fromParts("package", context.packageName, null)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        tryStartActivity(context, fallback)
    }

    private fun tryStartActivity(context: Context, intent: Intent): Boolean =
        runCatching {
            context.startActivity(intent)
            true
        }.getOrDefault(false)
}
