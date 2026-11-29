package labs.hongducdev.magickit.service

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowInsets
import android.view.WindowManager
import android.widget.FrameLayout
import androidx.core.app.NotificationCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import labs.hongducdev.magickit.MainActivity
import labs.hongducdev.magickit.core.adb.AdbConnectionState
import labs.hongducdev.magickit.core.adb.LocalAdbManager
import labs.hongducdev.magickit.core.honor.CircleToSearchTrigger
import labs.hongducdev.magickit.data.MagicKitPreferences
import labs.hongducdev.magickit.data.MagicKitSettings
import labs.hongducdev.magickit.utils.HapticUtil
import kotlin.math.abs
import kotlin.math.hypot

/**
 * Banking-app-safe navigation bar hold overlay service using SYSTEM_ALERT_WINDOW
 * (ZERO AccessibilityService — avoids banking apps blocking Accessibility).
 * Holding the bottom pill plays the YOYO-style AGSL glow + haptics and launches Google Lens / Gemini.
 */
class NavBarOverlayService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val mainHandler = Handler(Looper.getMainLooper())

    private lateinit var windowManager: WindowManager
    private lateinit var prefs: MagicKitPreferences
    private lateinit var trigger: CircleToSearchTrigger

    private var currentSettings = MagicKitSettings()
    private var touchBarView: View? = null
    private var glowView: YoyoGlowOverlayView? = null
    private var isGlowAttached = false

    private lateinit var adb: LocalAdbManager
    private var touchBarParams: WindowManager.LayoutParams? = null
    private var passThroughActive = false
    private var navBarHidden = false
    private var lastAdbConnectAttemptMs = 0L
    private val restoreTouchRunnable = Runnable { setBarTouchable(true) }

    private var downX = 0f
    private var downY = 0f
    private var downTime = 0L
    private var holdTriggered = false
    private var holdPending = false
    private var holdRunnable: Runnable? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(WindowManager::class.java)
        prefs = MagicKitPreferences(applicationContext)
        adb = LocalAdbManager.getInstance(applicationContext)
        trigger = CircleToSearchTrigger(applicationContext, adb)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }

        if (!Settings.canDrawOverlays(this)) {
            stopSelf()
            return START_NOT_STICKY
        }

        val ephemeralFgs = intent?.getBooleanExtra(EXTRA_EPHEMERAL_FGS, false) == true
        if (ephemeralFgs) {
            ensureChannel()
            startForegroundCompat(buildNotification())
        } else {
            // Remove legacy foreground-service channels so MagicKit notification settings stay clean.
            cleanupLegacyChannels()
        }
        instance = this
        _isRunning.value = true

        scope.launch {
            prefs.settingsFlow.collect { settings ->
                currentSettings = settings
                HapticUtil.isAppHapticsEnabled.value = settings.hapticsEnabled
                HapticUtil.hapticMode.value = settings.hapticMode
                glowView?.setPalette(settings.glowPalette)
                syncTouchBar(settings)
                if (ephemeralFgs) {
                    stopForeground(STOP_FOREGROUND_REMOVE)
                }
            }
        }

        return START_STICKY
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        mainHandler.post {
            syncTouchBar(currentSettings)
        }
    }

    private fun startForegroundCompat(notification: Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun syncTouchBar(settings: MagicKitSettings) {
        val density = resources.displayMetrics.density
        val widthPx = (settings.barWidthDp.coerceIn(60, 240) * density).toInt()
        // NavigationBar0 sits above APPLICATION_OVERLAY in Z-order and eats touches in its bottom inset.
        // Anchor our 24dp touch strip flush on top of the system nav bar inset so thumb holds on the
        // nav bar hit a full 22-24dp active zone while bottom-edge Home swipes remain untouched.
        val navBarHeightPx = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            windowManager.currentWindowMetrics.windowInsets
                .getInsetsIgnoringVisibility(WindowInsets.Type.navigationBars()).bottom
        } else {
            (22 * density).toInt()
        }
        val heightPx = (settings.barHeightDp.coerceAtLeast(24) * density).toInt()

        // The strip therefore covers app content (e.g. a game's bottom "X" button): taps/swipes on it
        // that are not holds are handed back (see passTouchThrough), and it stops taking touches
        // while the foreground app is fullscreen with the navigation bar hidden.
        var flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
        if (passThroughActive || navBarHidden) flags = flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE

        val params = WindowManager.LayoutParams(
            widthPx,
            heightPx,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            flags,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            y = (navBarHeightPx - (2 * density).toInt()).coerceAtLeast(0)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                fitInsetsTypes = 0
            }
        }

        touchBarParams = params
        val existing = touchBarView
        if (existing != null) {
            runCatching { windowManager.updateViewLayout(existing, params) }
            return
        }

        val slop = ViewConfiguration.get(this).scaledTouchSlop.toFloat()
        val bar = View(this).apply {
            // Virtually invisible (alpha 1/255) so it never shows on screen while still receiving holds
            setBackgroundColor(Color.argb(1, 0, 0, 0))
            setOnTouchListener { v, event ->
                handleBarTouch(v, event, slop)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                // Fullscreen apps (games, video) hide the navigation bar and often put controls at
                // the very bottom; stop intercepting there until the bar is visible again.
                setOnApplyWindowInsetsListener { _, insets ->
                    val hidden = !insets.isVisible(WindowInsets.Type.navigationBars())
                    if (hidden != navBarHidden) {
                        navBarHidden = hidden
                        applyTouchability()
                    }
                    insets
                }
            }
        }
        runCatching {
            windowManager.addView(bar, params)
            touchBarView = bar
        }
    }

    private fun handleBarTouch(view: View, event: MotionEvent, touchSlop: Float): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = event.rawX
                downY = event.rawY
                downTime = event.eventTime
                holdTriggered = false
                holdPending = true
                HapticUtil.performLightHaptic(view)
                // Pre-warm Google App while the user is holding so Circle to Search opens instantly
                CircleToSearchTrigger.warmUpGoogleApp(applicationContext)
                showGlow(currentSettings.holdDurationMs.toLong())

                val runnable = Runnable {
                    if (!holdPending) return@Runnable
                    holdPending = false
                    holdTriggered = true
                    HapticUtil.performHeavyHaptic(view)
                    fireGoogleTrigger()
                }
                holdRunnable = runnable
                mainHandler.postDelayed(runnable, currentSettings.holdDurationMs.toLong())
                return true
            }

            MotionEvent.ACTION_MOVE -> {
                if (holdPending) {
                    val dx = event.rawX - downX
                    val dy = event.rawY - downY
                    if (abs(dx) > touchSlop * 1.8f || abs(dy) > touchSlop * 1.4f) {
                        cancelPendingHold()
                    }
                }
                return true
            }

            MotionEvent.ACTION_UP -> {
                if (holdPending) cancelPendingHold()
                if (!holdTriggered) {
                    // Not a hold: this was a tap/swipe meant for the app underneath.
                    passTouchThrough(
                        downX, downY, event.rawX, event.rawY,
                        (event.eventTime - downTime).coerceAtLeast(1L),
                    )
                }
                return true
            }

            MotionEvent.ACTION_CANCEL -> {
                if (holdPending) cancelPendingHold()
                return true
            }
        }
        return false
    }

    /**
     * Hands a non-hold gesture back to the app below: the strip becomes non-touchable (so the next
     * touches reach the app natively) and, when Wireless ADB is connected, the same gesture is
     * replayed at its screen position. Touchability returns after [PASS_THROUGH_IDLE_MS].
     */
    private fun passTouchThrough(x1: Float, y1: Float, x2: Float, y2: Float, durationMs: Long) {
        setBarTouchable(false)
        scheduleTouchRestore()

        if (adb.state.value !is AdbConnectionState.Connected) {
            // Connect in the background so later pass-throughs can be replayed; never replay late.
            val now = SystemClock.elapsedRealtime()
            if (now - lastAdbConnectAttemptMs > ADB_RETRY_INTERVAL_MS) {
                lastAdbConnectAttemptMs = now
                scope.launch { adb.autoConnect() }
            }
            return
        }

        val isTap = hypot(x2 - x1, y2 - y1) < ViewConfiguration.get(this).scaledTouchSlop
        val command = if (isTap) {
            "input tap ${x1.toInt()} ${y1.toInt()}"
        } else {
            "input swipe ${x1.toInt()} ${y1.toInt()} ${x2.toInt()} ${y2.toInt()} $durationMs"
        }
        // Wait until the window manager has applied FLAG_NOT_TOUCHABLE, otherwise the replayed
        // gesture would land on this strip again.
        mainHandler.postDelayed({
            if (passThroughActive) scope.launch { adb.exec(command) }
        }, REPLAY_DELAY_MS)
    }

    private fun scheduleTouchRestore() {
        mainHandler.removeCallbacks(restoreTouchRunnable)
        mainHandler.postDelayed(restoreTouchRunnable, PASS_THROUGH_IDLE_MS)
    }

    private fun setBarTouchable(touchable: Boolean) {
        passThroughActive = !touchable
        applyTouchability()
    }

    private fun applyTouchability() {
        val view = touchBarView ?: return
        val params = touchBarParams ?: return
        val newFlags = if (!passThroughActive && !navBarHidden) {
            params.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE.inv()
        } else {
            params.flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
        }
        if (newFlags == params.flags) return
        params.flags = newFlags
        runCatching { windowManager.updateViewLayout(view, params) }
    }

    private fun cancelPendingHold() {
        holdPending = false
        holdRunnable?.let { mainHandler.removeCallbacks(it) }
        holdRunnable = null
        glowView?.cancelGlow { detachGlow() }
    }

    private fun showGlow(durationMs: Long) {
        val view = glowView ?: YoyoGlowOverlayView(this).also {
            it.setPalette(currentSettings.glowPalette)
            glowView = it
        }
        if (!isGlowAttached) {
            val params = WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                    WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT,
            ).apply {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    fitInsetsTypes = 0
                }
            }
            runCatching {
                windowManager.addView(view, params)
                isGlowAttached = true
            }
        }
        view.startHoldProgress(durationMs)
    }

    private fun detachGlow() {
        val view = glowView ?: return
        if (isGlowAttached) {
            runCatching { windowManager.removeView(view) }
            isGlowAttached = false
        }
    }

    private fun fireGoogleTrigger() {
        scope.launch {
            // Temporarily hide touch bar & detach glow so Circle to Search sees a clean screen
            touchBarView?.visibility = View.INVISIBLE
            glowView?.playTriggerBurst { detachGlow() }
            try {
                trigger.trigger(currentSettings.triggerMode)
            } finally {
                mainHandler.postDelayed({ touchBarView?.visibility = View.VISIBLE }, 900L)
            }
        }
    }

    fun triggerFromExternal(playGlow: Boolean = true) {
        if (playGlow) {
            showGlow(260L)
            mainHandler.postDelayed({ fireGoogleTrigger() }, 240L)
        } else {
            fireGoogleTrigger()
        }
    }

    private fun removeTouchBar() {
        touchBarView?.let { runCatching { windowManager.removeView(it) } }
        touchBarView = null
    }

    private fun cleanupLegacyChannels() {
        val mgr = getSystemService(NotificationManager::class.java) ?: return
        mgr.deleteNotificationChannel(LEGACY_CHANNEL_ID)
        mgr.deleteNotificationChannel(LEGACY_CHANNEL_ID_V2)
        mgr.deleteNotificationChannel(CHANNEL_ID)
    }

    private fun ensureChannel() {
        val mgr = getSystemService(NotificationManager::class.java)
        mgr.deleteNotificationChannel(LEGACY_CHANNEL_ID)
        mgr.deleteNotificationChannel(LEGACY_CHANNEL_ID_V2)
        if (mgr.getNotificationChannel(CHANNEL_ID) == null) {
            val ch = NotificationChannel(
                CHANNEL_ID,
                "Cử chỉ thanh điều hướng MagicKit",
                NotificationManager.IMPORTANCE_MIN,
            ).apply {
                description = "Giữ thanh điều hướng để mở Google (không dùng Trợ năng)"
                setShowBadge(false)
                setSound(null, null)
                enableVibration(false)
            }
            mgr.createNotificationChannel(ch)
        }
    }

    private fun buildNotification(): Notification {
        val openApp = PendingIntent.getActivity(
            this,
            10,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val stopAction = PendingIntent.getService(
            this,
            11,
            Intent(this, NavBarOverlayService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(dev.bluehouse.bada.service.R.drawable.ic_stat_magickit)
            .setContentTitle("MagicKit · Giữ thanh điều hướng đang bật")
            .setContentText("Giữ mép dưới để mở Google · Không dùng Trợ năng")
            .setOngoing(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .setContentIntent(openApp)
            .addAction(0, "Tạm tắt", stopAction)
            .build()
    }

    override fun onDestroy() {
        holdRunnable?.let { mainHandler.removeCallbacks(it) }
        mainHandler.removeCallbacks(restoreTouchRunnable)
        removeTouchBar()
        detachGlow()
        scope.cancel()
        if (instance === this) instance = null
        _isRunning.value = false
        super.onDestroy()
    }

    companion object {
        private const val CHANNEL_ID = "magickit_nav_overlay_v3"
        private const val LEGACY_CHANNEL_ID = "magickit_nav_overlay"
        private const val LEGACY_CHANNEL_ID_V2 = "magickit_nav_overlay_v2"
        private const val NOTIFICATION_ID = 4105
        private const val ACTION_STOP = "labs.hongducdev.magickit.ACTION_STOP_NAV_OVERLAY"
        private const val EXTRA_EPHEMERAL_FGS = "extra_ephemeral_fgs"
        private const val PASS_THROUGH_IDLE_MS = 1_000L
        private const val REPLAY_DELAY_MS = 48L
        private const val ADB_RETRY_INTERVAL_MS = 30_000L

        private val _isRunning = MutableStateFlow(false)
        val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()

        @Volatile
        private var instance: NavBarOverlayService? = null

        fun start(context: Context) {
            if (!Settings.canDrawOverlays(context)) return
            val intent = Intent(context, NavBarOverlayService::class.java)
            runCatching {
                context.startService(intent)
            }.onFailure {
                // Background start (e.g. BOOT_COMPLETED) requires FGS; service immediately
                // detaches the notification once the overlay window is attached.
                intent.putExtra(EXTRA_EPHEMERAL_FGS, true)
                context.startForegroundService(intent)
            }
        }

        fun stop(context: Context) {
            context.startService(Intent(context, NavBarOverlayService::class.java).setAction(ACTION_STOP))
        }

        fun triggerNow(playGlow: Boolean = true): Boolean {
            val svc = instance ?: return false
            svc.triggerFromExternal(playGlow)
            return true
        }
    }
}
