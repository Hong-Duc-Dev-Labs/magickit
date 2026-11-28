package labs.hongducdev.magickit

import android.app.Application
import dev.bluehouse.bada.discovery.diagnostics.DiagnosticLog
import dev.bluehouse.bada.service.receiver.ReceiverForegroundService
import labs.hongducdev.magickit.ui.quickshare.QuickShareConsentActivity

class MagicKitApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        ReceiverForegroundService.openAppTarget = MainActivity::class.java
        ReceiverForegroundService.consentTrampolineTarget = QuickShareConsentActivity::class.java
        getExternalFilesDir(null)?.let { DiagnosticLog.configureFileSink(it) }
    }
}
