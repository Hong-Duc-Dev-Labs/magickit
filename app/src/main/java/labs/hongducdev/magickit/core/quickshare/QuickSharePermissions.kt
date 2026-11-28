package labs.hongducdev.magickit.core.quickshare

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat

object QuickShareActions {
    const val ACTION_SEND_FOLDER: String = "labs.hongducdev.magickit.action.QUICK_SHARE_SEND_FOLDER"
}

object QuickSharePermissions {
    fun requiredPermissions(sdkInt: Int = Build.VERSION.SDK_INT): List<String> = buildList {
        if (sdkInt < Build.VERSION_CODES.S) {
            add(Manifest.permission.ACCESS_FINE_LOCATION)
        } else {
            add(Manifest.permission.BLUETOOTH_ADVERTISE)
            add(Manifest.permission.BLUETOOTH_SCAN)
            add(Manifest.permission.BLUETOOTH_CONNECT)
        }
        if (sdkInt >= Build.VERSION_CODES.TIRAMISU) {
            add(Manifest.permission.NEARBY_WIFI_DEVICES)
            add(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    fun missingPermissions(context: Context, sdkInt: Int = Build.VERSION.SDK_INT): List<String> =
        requiredPermissions(sdkInt).filter { permission ->
            ContextCompat.checkSelfPermission(context, permission) != PackageManager.PERMISSION_GRANTED
        }

    fun hasMandatoryDiscoveryPermission(context: Context, sdkInt: Int = Build.VERSION.SDK_INT): Boolean {
        if (sdkInt >= Build.VERSION_CODES.TIRAMISU) {
            return ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.NEARBY_WIFI_DEVICES,
            ) == PackageManager.PERMISSION_GRANTED
        }
        return true
    }

    fun friendlyName(permission: String): String = when (permission) {
        Manifest.permission.NEARBY_WIFI_DEVICES -> "Thiết bị Wi-Fi lân cận"
        Manifest.permission.BLUETOOTH_SCAN -> "Quét Bluetooth"
        Manifest.permission.BLUETOOTH_ADVERTISE -> "Phát tín hiệu Bluetooth"
        Manifest.permission.BLUETOOTH_CONNECT -> "Kết nối Bluetooth"
        Manifest.permission.POST_NOTIFICATIONS -> "Thông báo"
        Manifest.permission.ACCESS_FINE_LOCATION -> "Vị trí (quét thiết bị lân cận)"
        else -> permission.substringAfterLast('.')
    }
}
