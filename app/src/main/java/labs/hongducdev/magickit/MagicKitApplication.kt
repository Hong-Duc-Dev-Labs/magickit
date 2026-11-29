package labs.hongducdev.magickit

import android.app.Application
import android.app.NotificationManager
import dev.bluehouse.bada.discovery.diagnostics.DiagnosticLog
import dev.bluehouse.bada.service.receiver.ReceiverForegroundService
import labs.hongducdev.magickit.ui.quickshare.QuickShareConsentActivity

class MagicKitApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        ReceiverForegroundService.openAppTarget = MainActivity::class.java
        ReceiverForegroundService.consentTrampolineTarget = QuickShareConsentActivity::class.java
        getExternalFilesDir(null)?.let { DiagnosticLog.configureFileSink(it) }
        deleteRemovedNotificationChannels()
    }

    /** Drops channels of features that no longer exist so they stop showing in notification settings. */
    private fun deleteRemovedNotificationChannels() {
        val manager = getSystemService(NotificationManager::class.java) ?: return
        REMOVED_CHANNEL_IDS.forEach { id -> runCatching { manager.deleteNotificationChannel(id) } }
    }

    private companion object {
        /** The offline "Ok Google" listener was removed; these were its notification channels. */
        val REMOVED_CHANNEL_IDS = listOf("magickit_ok_google", "magickit_ok_google_v2", "magickit_ok_google_v3")
    }
}
