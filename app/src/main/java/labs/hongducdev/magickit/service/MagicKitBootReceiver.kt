package labs.hongducdev.magickit.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Settings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import labs.hongducdev.magickit.data.MagicKitPreferences

/**
 * Restores the enabled NavBarOverlayService
 * after device reboot or app update (EasyTap BootReceiver pattern).
 */
class MagicKitBootReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (action != Intent.ACTION_BOOT_COMPLETED && action != Intent.ACTION_MY_PACKAGE_REPLACED) {
            return
        }

        val pendingResult = goAsync()
        val appCtx = context.applicationContext
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val settings = MagicKitPreferences(appCtx).settingsFlow.first()
                if (settings.navHoldEnabled && Settings.canDrawOverlays(appCtx)) {
                    runCatching { NavBarOverlayService.start(appCtx) }
                }
            } finally {
                pendingResult.finish()
            }
        }
    }
}
