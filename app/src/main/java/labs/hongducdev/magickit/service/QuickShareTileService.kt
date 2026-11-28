package labs.hongducdev.magickit.service

import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import dev.bluehouse.bada.service.receiver.MdnsVisibilityOverrideHolder
import dev.bluehouse.bada.service.receiver.ReceiverForegroundService
import dev.bluehouse.bada.service.receiver.ReceiverMasterSwitch
import labs.hongducdev.magickit.core.quickshare.QuickSharePermissions

class QuickShareTileService : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        refreshTile()
    }

    override fun onClick() {
        super.onClick()
        val currentlyVisible = ReceiverMasterSwitch.isEnabled(this) && MdnsVisibilityOverrideHolder.isActive
        if (currentlyVisible) {
            MdnsVisibilityOverrideHolder.setAlwaysVisible(false)
        } else {
            if (!QuickSharePermissions.hasMandatoryDiscoveryPermission(this)) {
                refreshTile()
                return
            }
            ReceiverMasterSwitch.from(this).setEnabled(true)
            MdnsVisibilityOverrideHolder.setAlwaysVisible(true)
            ReceiverForegroundService.start(this)
        }
        refreshTile()
    }

    private fun refreshTile() {
        val tile = qsTile ?: return
        val active = ReceiverMasterSwitch.isEnabled(this) && MdnsVisibilityOverrideHolder.isActive
        tile.state = if (active) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.subtitle = if (active) "Đang hiển thị" else "Đã tắt"
        tile.updateTile()
    }
}
