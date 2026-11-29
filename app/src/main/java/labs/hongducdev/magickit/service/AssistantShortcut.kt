package labs.hongducdev.magickit.service

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.provider.Settings

/**
 * The "Trợ lý Google" launcher entry (activity-alias of [AssistTriggerActivity]) and its binding to
 * the MagicOS double-press power shortcut.
 *
 * MagicOS keeps the shortcut in two settings, read by HwPhoneWindowManager.startAppForStatusBars:
 * - global [POWER_DOUBLE_CLICK_MODE] = [MODE_OPEN_APP] selects "Mở một ứng dụng cụ thể";
 * - secure [POWER_DOUBLE_CLICK_TARGET] = "0+<package>+<activity>" names the activity to start.
 * The MagicOS settings pages are signature-protected, so writing these two values (with
 * WRITE_SECURE_SETTINGS) is the only way a third-party app can set the shortcut for the user.
 */
object AssistantShortcut {
    /** A double-press power binding as MagicOS stores it; null means the setting is absent. */
    data class PowerBinding(val mode: Int?, val target: String?)

    private const val ALIAS_SIMPLE_NAME = "AssistantShortcut"

    const val POWER_DOUBLE_CLICK_MODE = "persist.sys.shortcut.power_double_click"
    const val POWER_DOUBLE_CLICK_TARGET = "persist.sys.shortcut.power_double_click_open_target_app"
    const val MODE_OPEN_APP = 10

    fun component(context: Context): ComponentName =
        ComponentName(context.packageName, "${context.packageName}.$ALIAS_SIMPLE_NAME")

    /** Builds the MagicOS "open a specific app" target value; the leading 0 is what the system picker writes. */
    fun openAppTarget(packageName: String, className: String): String = "0+$packageName+$className"

    /** True when [value] names packageName/className in the MagicOS "0+package+activity" format. */
    fun isOpenAppTarget(value: String?, packageName: String, className: String): Boolean {
        val parts = value?.split('+') ?: return false
        return parts.size > 2 && parts[1] == packageName && parts[2] == className
    }

    fun isVisible(context: Context): Boolean =
        context.packageManager.getComponentEnabledSetting(component(context)) !=
            PackageManager.COMPONENT_ENABLED_STATE_DISABLED

    fun setVisible(context: Context, visible: Boolean) {
        val state = if (visible) {
            PackageManager.COMPONENT_ENABLED_STATE_DEFAULT
        } else {
            PackageManager.COMPONENT_ENABLED_STATE_DISABLED
        }
        context.packageManager.setComponentEnabledSetting(
            component(context),
            state,
            PackageManager.DONT_KILL_APP,
        )
    }

    fun isAssignedToPowerDoubleClick(context: Context): Boolean {
        val resolver = context.contentResolver
        val mode = runCatching { Settings.Global.getInt(resolver, POWER_DOUBLE_CLICK_MODE) }.getOrNull()
        val target = runCatching { Settings.Secure.getString(resolver, POWER_DOUBLE_CLICK_TARGET) }.getOrNull()
        val alias = component(context)
        return mode == MODE_OPEN_APP && isOpenAppTarget(target, alias.packageName, alias.className)
    }

    fun readPowerBinding(context: Context): PowerBinding {
        val resolver = context.contentResolver
        return PowerBinding(
            mode = runCatching { Settings.Global.getInt(resolver, POWER_DOUBLE_CLICK_MODE) }.getOrNull(),
            target = runCatching { Settings.Secure.getString(resolver, POWER_DOUBLE_CLICK_TARGET) }.getOrNull(),
        )
    }

    /**
     * The binding to bring back when unassigning: the one saved before assigning, or — when nothing
     * was saved — an empty target so the shortcut no longer points at this app (mode left as is).
     */
    fun bindingToRestore(saved: PowerBinding?): PowerBinding = saved ?: PowerBinding(mode = null, target = "")

    /** Binds double-press power to the entry; needs WRITE_SECURE_SETTINGS. Returns false if denied. */
    fun assignToPowerDoubleClick(context: Context): Boolean {
        val alias = component(context)
        return writePowerBinding(context, PowerBinding(MODE_OPEN_APP, openAppTarget(alias.packageName, alias.className)))
    }

    /** Writes [binding]; a null mode is left untouched and a null target is written empty. */
    fun writePowerBinding(context: Context, binding: PowerBinding): Boolean = runCatching {
        val resolver = context.contentResolver
        Settings.Secure.putString(resolver, POWER_DOUBLE_CLICK_TARGET, binding.target.orEmpty())
        binding.mode?.let { Settings.Global.putInt(resolver, POWER_DOUBLE_CLICK_MODE, it) }
        true
    }.getOrDefault(false)
}
