package labs.hongducdev.magickit.service

import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import labs.hongducdev.magickit.core.adb.LocalAdbManager
import labs.hongducdev.magickit.core.honor.CircleToSearchTrigger
import labs.hongducdev.magickit.data.MagicKitPreferences

class CircleSearchTileService : TileService() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    override fun onStartListening() {
        super.onStartListening()
        qsTile?.apply {
            state = Tile.STATE_INACTIVE
            updateTile()
        }
    }

    override fun onClick() {
        super.onClick()
        scope.launch {
            delay(280L)
            if (!NavBarOverlayService.triggerNow(playGlow = true)) {
                val settings = MagicKitPreferences(applicationContext).settingsFlow.first()
                val trigger = CircleToSearchTrigger(
                    applicationContext,
                    LocalAdbManager.getInstance(applicationContext),
                )
                trigger.trigger(settings.triggerMode)
            }
        }
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }
}
