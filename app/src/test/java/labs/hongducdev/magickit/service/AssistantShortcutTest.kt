package labs.hongducdev.magickit.service

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AssistantShortcutTest {

    private val pkg = "labs.hongducdev.magickit"
    private val alias = "labs.hongducdev.magickit.AssistantShortcut"

    @Test
    fun `target uses the format the MagicOS picker writes`() {
        // Value observed on device after picking an app in Lối tắt & cử chỉ → Nhấn đúp nút nguồn
        assertEquals("0+$pkg+$alias", AssistantShortcut.openAppTarget(pkg, alias))
    }

    @Test
    fun `recognises only the assistant alias as the current target`() {
        assertTrue(AssistantShortcut.isOpenAppTarget("0+$pkg+$alias", pkg, alias))
        assertFalse(AssistantShortcut.isOpenAppTarget("0+$pkg+$pkg.MainActivity", pkg, alias))
        assertFalse(AssistantShortcut.isOpenAppTarget("", pkg, alias))
        assertFalse(AssistantShortcut.isOpenAppTarget(null, pkg, alias))
        assertFalse(AssistantShortcut.isOpenAppTarget("0+$pkg", pkg, alias))
    }

    @Test
    fun `unassigning restores the binding saved before assigning`() {
        val previous = AssistantShortcut.PowerBinding(mode = 4, target = "")
        assertEquals(previous, AssistantShortcut.bindingToRestore(previous))
    }

    @Test
    fun `unassigning without a saved binding only clears the target pointing at this app`() {
        assertEquals(
            AssistantShortcut.PowerBinding(mode = null, target = ""),
            AssistantShortcut.bindingToRestore(null),
        )
    }
}
