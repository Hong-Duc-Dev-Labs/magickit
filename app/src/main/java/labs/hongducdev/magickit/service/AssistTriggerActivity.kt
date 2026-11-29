package labs.hongducdev.magickit.service

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.util.Log
import android.view.WindowManager
import android.widget.Toast
import labs.hongducdev.magickit.core.honor.CircleToSearchTrigger
import labs.hongducdev.magickit.core.honor.HonorAssistantController

/**
 * Translucent bridge activity that opens Google Assistant / Gemini voice mode by calling the public
 * Activity.showAssist(args) API (invocation_type = 6 / POWER_LONG_PRESS), so it works from the
 * background or lockscreen without Wireless ADB.
 *
 * It is also published as the "Trợ lý Google" launcher entry (activity-alias in the manifest), so
 * system "open a specific app" pickers — MagicOS double-press power / volume-down, the AI button —
 * and any launcher or gesture app can bind it directly. Because any app can start it, it never
 * changes the system assistant: when Google is not the bound assistant (e.g. after restoring YOYO)
 * it opens Google through package-targeted voice intents instead of showAssist().
 */
class AssistTriggerActivity : Activity() {

    private var dispatched: Boolean = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        @Suppress("DEPRECATION")
        window.apply {
            addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS)
            statusBarColor = Color.TRANSPARENT
            navigationBarColor = Color.TRANSPARENT
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                isStatusBarContrastEnforced = false
                isNavigationBarContrastEnforced = false
            }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                    WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON,
            )
        }
        // Launched straight from a system shortcut: wake Google in case MagicOS froze it.
        CircleToSearchTrigger.warmUpGoogleApp(this)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        dispatched = false
        if (hasWindowFocus()) {
            onWindowFocusChanged(true)
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (!hasFocus) return
        if (dispatched) {
            closeQuietly()
            return
        }
        dispatched = true

        val googleBound = isGoogleBoundAssistant()
        val ok = googleBound && runCatching {
            showAssist(Bundle().apply { putInt("invocation_type", INVOCATION_POWER_LONG_PRESS) })
        }.getOrDefault(false)
        Log.i(TAG, "showAssist(invocation_type=6)=$ok googleBound=$googleBound")
        if (!ok) {
            // Google only opens its listening overlay when it is the system assistant; otherwise open
            // the Google app and tell the user how to switch, instead of overriding their choice.
            if (!googleBound) {
                Toast.makeText(
                    this,
                    "Google chưa là trợ lý mặc định — bật \"Trợ lý Google & CTS\" trong MagicKit để mở thẳng chế độ nghe",
                    Toast.LENGTH_LONG,
                ).show()
            }
            launchFallbackIntents()
            closeQuietly()
        }
    }

    override fun onStop() {
        if (dispatched && !isChangingConfigurations) {
            closeQuietly()
        }
        super.onStop()
    }

    private fun isGoogleBoundAssistant(): Boolean =
        Settings.Secure.getString(contentResolver, "voice_interaction_service")
            ?.startsWith("${HonorAssistantController.GOOGLE_PACKAGE}/") == true

    private fun launchFallbackIntents(): Boolean {
        // ACTION_ASSIST first: on MagicOS it is the only Google intent that still shows UI when
        // Google is not the bound assistant (VOICE_COMMAND then resolves but displays nothing).
        val candidates = listOf(
            Intent(Intent.ACTION_ASSIST).setPackage(HonorAssistantController.GOOGLE_PACKAGE),
            Intent(Intent.ACTION_VOICE_COMMAND).setPackage(HonorAssistantController.GOOGLE_PACKAGE),
            Intent(Intent.ACTION_VOICE_COMMAND),
            Intent(Intent.ACTION_ASSIST),
        )
        return candidates.any { intent ->
            runCatching {
                startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                true
            }.getOrDefault(false)
        }
    }

    private fun closeQuietly() {
        if (isFinishing) return
        finish()
        @Suppress("DEPRECATION")
        overridePendingTransition(0, 0)
    }

    companion object {
        private const val TAG = "MagicKitAssistBridge"
        private const val INVOCATION_POWER_LONG_PRESS = 6

        fun launch(context: Context): Boolean {
            return runCatching {
                val intent = Intent(context, AssistTriggerActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION)
                }
                context.startActivity(intent)
                true
            }.getOrElse { err ->
                Log.w(TAG, "Failed to launch AssistTriggerActivity: ${err.message}")
                false
            }
        }
    }
}
