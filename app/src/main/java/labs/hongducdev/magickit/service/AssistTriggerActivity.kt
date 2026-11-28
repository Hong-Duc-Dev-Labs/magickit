package labs.hongducdev.magickit.service

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.util.Log
import android.view.WindowManager
import labs.hongducdev.magickit.core.honor.HonorAssistantController
import java.lang.ref.WeakReference

/**
 * Translucent bridge activity modeled after VXM's TriggerActivity:
 * wakes the lockscreen if needed and calls the public Activity.showAssist(args) API
 * (invocation_type = 6 / POWER_LONG_PRESS) so Google Assistant / Gemini opens reliably
 * even from background or lockscreen without Wireless ADB.
 */
class AssistTriggerActivity : Activity() {

    private var sessionId: Long = 0L
    private var dispatched: Boolean = false
    private val closeTimeout = Runnable { closeQuietly() }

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

        sessionId = intent.getLongExtra(EXTRA_SESSION_ID, 0L)
        activeRef = WeakReference(this)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        val next = intent.getLongExtra(EXTRA_SESSION_ID, 0L)
        if (next != sessionId) {
            window.decorView.removeCallbacks(closeTimeout)
            sessionId = next
            dispatched = false
            if (hasWindowFocus()) {
                onWindowFocusChanged(true)
            }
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

        val args = Bundle().apply {
            putInt("invocation_type", INVOCATION_POWER_LONG_PRESS)
        }
        val ok = runCatching { showAssist(args) }.getOrDefault(false)
        Log.i(TAG, "showAssist(invocation_type=6)=$ok session=$sessionId")
        if (ok) {
            OkGoogleVoiceService.notifyAssistantEvent(this, OkGoogleVoiceService.ACTION_ASSISTANT_STARTED, sessionId)
            window.decorView.postDelayed(closeTimeout, 120_000L)
        } else {
            // Fallback to voice/assist intents if system assistant role is not bound to Google yet
            val launched = launchFallbackIntents()
            if (launched) {
                OkGoogleVoiceService.notifyAssistantEvent(this, OkGoogleVoiceService.ACTION_ASSISTANT_STARTED, sessionId)
            }
            closeQuietly()
        }
    }

    override fun onStop() {
        if (dispatched && !isChangingConfigurations) {
            closeQuietly()
        }
        super.onStop()
    }

    override fun onDestroy() {
        window.decorView.removeCallbacks(closeTimeout)
        if (activeRef.get() === this) activeRef.clear()
        if (!isChangingConfigurations) {
            OkGoogleVoiceService.notifyAssistantEvent(this, OkGoogleVoiceService.ACTION_ASSISTANT_CLOSED, sessionId)
        }
        super.onDestroy()
    }

    private fun launchFallbackIntents(): Boolean {
        val candidates = listOf(
            Intent(Intent.ACTION_VOICE_COMMAND).setPackage(HonorAssistantController.GOOGLE_PACKAGE),
            Intent(Intent.ACTION_ASSIST).setPackage(HonorAssistantController.GOOGLE_PACKAGE),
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
        const val EXTRA_SESSION_ID = "wake_session"

        private var activeRef: WeakReference<AssistTriggerActivity> = WeakReference(null)

        fun hasSession(sessionId: Long): Boolean {
            val activity = activeRef.get() ?: return false
            return activity.sessionId == sessionId && !activity.isFinishing && !activity.isDestroyed
        }

        fun closeSession(sessionId: Long) {
            val activity = activeRef.get() ?: return
            if (activity.sessionId == sessionId) {
                activity.closeQuietly()
            }
        }

        fun launch(context: Context, sessionId: Long = 0L): Boolean {
            return runCatching {
                val intent = Intent(context, AssistTriggerActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION)
                    putExtra(EXTRA_SESSION_ID, sessionId)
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
