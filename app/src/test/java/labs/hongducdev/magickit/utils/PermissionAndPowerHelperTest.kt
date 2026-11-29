package labs.hongducdev.magickit.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PermissionAndPowerHelperTest {

    @Test
    fun `detects Honor and Huawei brands case-insensitively`() {
        assertTrue(PermissionAndPowerHelper.isHonorOrHuaweiBrand("HONOR", "HONOR"))
        assertTrue(PermissionAndPowerHelper.isHonorOrHuaweiBrand("HUAWEI", "HUAWEI"))
        assertFalse(PermissionAndPowerHelper.isHonorOrHuaweiBrand("Google", "google"))
        assertFalse(PermissionAndPowerHelper.isHonorOrHuaweiBrand(null, null))
    }

    @Test
    fun `readinessSummary counts MagicOS launch step only on Honor or Huawei`() {
        val allGrantedNonHonor = AppPermissionSnapshot(
            hasOverlayPermission = true,
            hasNotificationPermission = true,
            isIgnoringBatteryOptimizations = true,
            hasQuickSharePermissions = true,
            canInstallPackages = true,
            isHonorOrHuaweiDevice = false,
        )
        val nonHonorSummary = allGrantedNonHonor.readinessSummary(magicOsLaunchConfirmed = false)
        assertEquals(5, nonHonorSummary.completedCount)
        assertEquals(5, nonHonorSummary.totalCount)
        assertTrue(nonHonorSummary.isCoreReady)
        assertTrue(nonHonorSummary.isFullyReady)

        val honorUnconfirmed = allGrantedNonHonor.copy(isHonorOrHuaweiDevice = true)
            .readinessSummary(magicOsLaunchConfirmed = false)
        assertEquals(5, honorUnconfirmed.completedCount)
        assertEquals(6, honorUnconfirmed.totalCount)
        assertFalse(honorUnconfirmed.isFullyReady)

        val honorConfirmed = allGrantedNonHonor.copy(isHonorOrHuaweiDevice = true)
            .readinessSummary(magicOsLaunchConfirmed = true)
        assertEquals(6, honorConfirmed.completedCount)
        assertEquals(6, honorConfirmed.totalCount)
        assertTrue(honorConfirmed.isFullyReady)
    }
}
