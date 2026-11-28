package labs.hongducdev.magickit.core.adb

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.RemoteInput
import io.github.muntashirakon.adb.android.AdbMdns
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import labs.hongducdev.magickit.MainActivity
import java.net.Inet4Address

/**
 * Shizuku-style Wireless Debugging pairing foreground service:
 * discovers _adb-tls-pairing._tcp via mDNS, collects the 6-digit code via inline RemoteInput,
 * posts a separate persistent result notification, and redirects back to MainActivity on completion.
 */
class WirelessPairingService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var mdns: AdbMdns? = null
    private var discoveredHost: String = "127.0.0.1"
    private var discoveredPort: Int = -1
    private var lastNotifiedHost: String? = null
    private var lastNotifiedPort: Int = -1

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        ensureNotificationChannel()

        when (intent?.action) {
            ACTION_STOP -> {
                cancelPairingInputNotification()
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return START_NOT_STICKY
            }

            ACTION_SUBMIT_CODE -> {
                cancelPairingInputNotification()
                val results = RemoteInput.getResultsFromIntent(intent)
                val code = results?.getCharSequence(KEY_PAIRING_CODE)?.toString()?.trim().orEmpty()
                val host = intent.getStringExtra(EXTRA_HOST) ?: discoveredHost
                val port = intent.getIntExtra(EXTRA_PORT, discoveredPort)
                if (code.length == 6 && port > 0) {
                    performPairing(host, port, code)
                } else {
                    postResultNotification(
                        title = "Mã ghép nối không hợp lệ",
                        message = "Cần đúng 6 chữ số (cổng $port). Chạm để mở MagicKit.",
                        success = false,
                    )
                    stopForeground(STOP_FOREGROUND_REMOVE)
                    stopSelf()
                }
                return START_NOT_STICKY
            }

            else -> {
                lastNotifiedHost = null
                lastNotifiedPort = -1
                cancelPairingInputNotification()
                startForegroundCompat(buildSearchingNotification())
                startMdnsDiscovery()
                return START_NOT_STICKY
            }
        }
    }

    private fun startForegroundCompat(notification: Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                FOREGROUND_NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,
            )
        } else {
            startForeground(FOREGROUND_NOTIFICATION_ID, notification)
        }
    }

    private fun startMdnsDiscovery() {
        mdns?.stop()
        mdns = AdbMdns(
            applicationContext,
            AdbMdns.SERVICE_TYPE_TLS_PAIRING,
        ) { hostAddress, port ->
            if (port > 0) {
                // Prefer IPv4 or loopback 127.0.0.1 for reliable local TLS pairing on Android 14-17
                val resolvedHost = if (hostAddress is Inet4Address) {
                    hostAddress.hostAddress ?: "127.0.0.1"
                } else {
                    "127.0.0.1"
                }
                discoveredHost = resolvedHost
                discoveredPort = port
                if (lastNotifiedHost != resolvedHost || lastNotifiedPort != port) {
                    lastNotifiedHost = resolvedHost
                    lastNotifiedPort = port
                    notifyReadyForCode(resolvedHost, port)
                }
            }
        }.also { it.start() }
    }

    private fun performPairing(host: String, port: Int, code: String) {
        updateForegroundStatus("Đang ghép nối với $host:$port...")
        scope.launch {
            val adb = LocalAdbManager.getInstance(applicationContext)
            var pairResult = adb.pair(host, port, code)
            // Fallback to loopback if LAN IP pairing failed
            if (pairResult.isFailure && host != "127.0.0.1") {
                pairResult = adb.pair("127.0.0.1", port, code)
            }

            if (pairResult.isSuccess) {
                updateForegroundStatus("Ghép nối xong — đang kết nối Wireless ADB...")
                val connResult = adb.autoConnect(timeoutMs = 5_000L)
                val resultMsg = if (connResult.isSuccess) {
                    "Đã ghép nối và kết nối Wireless ADB thành công!"
                } else {
                    "Ghép nối thành công! Đang quay lại MagicKit để kết nối..."
                }
                postResultNotification(
                    title = "MagicKit · Ghép nối thành công",
                    message = resultMsg,
                    success = true,
                )
                stopForeground(STOP_FOREGROUND_REMOVE)
                launchMainActivity(pairingSuccess = true, message = resultMsg)
                stopSelf()
            } else {
                val errMsg = pairResult.exceptionOrNull()?.message
                    ?: "Ghép nối thất bại — hãy tạo mã 6 số mới và thử lại."
                postResultNotification(
                    title = "MagicKit · Ghép nối thất bại",
                    message = errMsg,
                    success = false,
                )
                stopForeground(STOP_FOREGROUND_REMOVE)
                launchMainActivity(pairingSuccess = false, message = errMsg)
                stopSelf()
            }
        }
    }

    private fun launchMainActivity(pairingSuccess: Boolean, message: String) {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP,
            )
            putExtra(EXTRA_PAIRING_RESULT_SUCCESS, pairingSuccess)
            putExtra(EXTRA_PAIRING_RESULT_MESSAGE, message)
        }
        runCatching { startActivity(openIntent) }
    }

    private fun openAppPendingIntent(pairingSuccess: Boolean, message: String): PendingIntent {
        val intent = Intent(this, MainActivity::class.java).apply {
            addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP,
            )
            putExtra(EXTRA_PAIRING_RESULT_SUCCESS, pairingSuccess)
            putExtra(EXTRA_PAIRING_RESULT_MESSAGE, message)
        }
        return PendingIntent.getActivity(
            this,
            3,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun stopPendingIntent(): PendingIntent = PendingIntent.getService(
        this,
        1,
        Intent(this, WirelessPairingService::class.java).setAction(ACTION_STOP),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    private fun cancelPairingInputNotification() {
        getSystemService(NotificationManager::class.java).cancel(PAIRING_INPUT_NOTIFICATION_ID)
    }

    private fun buildSearchingNotification(): Notification {
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(dev.bluehouse.bada.service.R.drawable.ic_stat_magickit)
            .setColor(0xFF4F8CFF.toInt())
            .setContentTitle("MagicKit đang tìm dịch vụ ghép nối")
            .setContentText("Mở Gỡ lỗi không dây → Ghép nối bằng mã ghép nối")
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .addExtras(
                android.os.Bundle().apply {
                    putBoolean("android.requestPromotedOngoing", true)
                    putCharSequence("android.shortCriticalText", "ADB Pair")
                },
            )
            .addAction(0, "Hủy", stopPendingIntent())
            .build()
    }

    private fun notifyReadyForCode(host: String, port: Int) {
        val remoteInput = RemoteInput.Builder(KEY_PAIRING_CODE)
            .setLabel("Nhập mã ghép nối 6 số")
            .build()

        val replyIntent = Intent(this, WirelessPairingService::class.java).apply {
            action = ACTION_SUBMIT_CODE
            putExtra(EXTRA_HOST, host)
            putExtra(EXTRA_PORT, port)
        }
        val replyPendingIntent = PendingIntent.getService(
            this,
            2,
            replyIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
        )

        val replyAction = NotificationCompat.Action.Builder(
            android.R.drawable.ic_menu_send,
            "Nhập mã ghép nối",
            replyPendingIntent,
        )
            .addRemoteInput(remoteInput)
            .setShowsUserInterface(false)
            .setSemanticAction(NotificationCompat.Action.SEMANTIC_ACTION_REPLY)
            .build()

        // Keep live status in Magic Capsule / promoted ongoing pill without stealing heads-up alert.
        val capsuleNotification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(dev.bluehouse.bada.service.R.drawable.ic_stat_magickit)
            .setColor(0xFF4F8CFF.toInt())
            .setContentTitle("Đã tìm thấy cổng ghép nối ($port)")
            .setContentText("Mở thông báo MagicKit để nhập mã 6 chữ số")
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .addExtras(
                android.os.Bundle().apply {
                    putBoolean("android.requestPromotedOngoing", true)
                    putCharSequence("android.shortCriticalText", "Nhập mã")
                },
            )
            .addAction(0, "Hủy", stopPendingIntent())
            .build()

        // Post a separate standard notification (not promoted/ongoing) so MagicOS renders the RemoteInput action.
        val inputNotification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(dev.bluehouse.bada.service.R.drawable.ic_stat_magickit)
            .setColor(0xFF4F8CFF.toInt())
            .setContentTitle("Nhập mã ghép nối ($port)")
            .setContentText("Chạm 'Nhập mã ghép nối' và điền 6 chữ số")
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setAutoCancel(false)
            .addAction(replyAction)
            .addAction(0, "Hủy", stopPendingIntent())
            .build()

        val mgr = getSystemService(NotificationManager::class.java)
        mgr.notify(FOREGROUND_NOTIFICATION_ID, capsuleNotification)
        mgr.cancel(PAIRING_INPUT_NOTIFICATION_ID)
        mgr.notify(PAIRING_INPUT_NOTIFICATION_ID, inputNotification)
    }

    private fun updateForegroundStatus(message: String) {
        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(dev.bluehouse.bada.service.R.drawable.ic_stat_magickit)
            .setColor(0xFF4F8CFF.toInt())
            .setContentTitle("MagicKit Wireless ADB")
            .setContentText(message)
            .setProgress(0, 0, true)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .addExtras(
                android.os.Bundle().apply {
                    putBoolean("android.requestPromotedOngoing", true)
                    putCharSequence("android.shortCriticalText", "Đang ghép")
                },
            )
            .build()
        getSystemService(NotificationManager::class.java).notify(FOREGROUND_NOTIFICATION_ID, notification)
    }

    /** Posted on a separate notification ID so stopSelf() never dismisses the result banner. */
    private fun postResultNotification(title: String, message: String, success: Boolean) {
        val openIntent = openAppPendingIntent(success, message)
        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(dev.bluehouse.bada.service.R.drawable.ic_stat_magickit)
            .setColor(0xFF4F8CFF.toInt())
            .setContentTitle(title)
            .setContentText(message)
            .setStyle(NotificationCompat.BigTextStyle().bigText(message))
            .setContentIntent(openIntent)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .addAction(0, "Mở MagicKit", openIntent)
            .build()
        getSystemService(NotificationManager::class.java).notify(RESULT_NOTIFICATION_ID, notification)
    }

    private fun ensureNotificationChannel() {
        val mgr = getSystemService(NotificationManager::class.java)
        if (mgr.getNotificationChannel(CHANNEL_ID) == null) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Wireless ADB Pairing",
                NotificationManager.IMPORTANCE_HIGH,
            ).apply {
                description = "Ghép nối Gỡ lỗi không dây trực tiếp cho MagicKit"
            }
            mgr.createNotificationChannel(channel)
        }
    }

    override fun onDestroy() {
        cancelPairingInputNotification()
        mdns?.stop()
        mdns = null
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val CHANNEL_ID = "magickit_wireless_pairing"
        private const val FOREGROUND_NOTIFICATION_ID = 4101
        private const val RESULT_NOTIFICATION_ID = 4102
        private const val PAIRING_INPUT_NOTIFICATION_ID = 4103
        private const val ACTION_STOP = "labs.hongducdev.magickit.ACTION_STOP_PAIRING"
        private const val ACTION_SUBMIT_CODE = "labs.hongducdev.magickit.ACTION_SUBMIT_CODE"
        private const val KEY_PAIRING_CODE = "pairing_code"
        private const val EXTRA_HOST = "extra_host"
        private const val EXTRA_PORT = "extra_port"

        const val EXTRA_PAIRING_RESULT_SUCCESS = "extra_pairing_result_success"
        const val EXTRA_PAIRING_RESULT_MESSAGE = "extra_pairing_result_message"

        fun start(context: Context) {
            val intent = Intent(context, WirelessPairingService::class.java)
            context.startForegroundService(intent)
        }

        fun stop(context: Context) {
            val intent = Intent(context, WirelessPairingService::class.java).setAction(ACTION_STOP)
            context.startService(intent)
        }
    }
}
