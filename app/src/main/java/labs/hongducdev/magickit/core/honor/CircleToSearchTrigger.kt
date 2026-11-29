package labs.hongducdev.magickit.core.honor

import android.annotation.SuppressLint
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.util.Log
import android.widget.Toast
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import labs.hongducdev.magickit.core.adb.ShellExecutor
import labs.hongducdev.magickit.service.AssistTriggerActivity
import org.lsposed.hiddenapibypass.HiddenApiBypass
import java.io.File

sealed interface TriggerResult {
    data class Success(val method: String) : TriggerResult
    data class Failure(val reason: String) : TriggerResult
}

/**
 * Triggers Google Circle to Search (Omnient), Gemini overlay, Google Lens, and Ok Google voice
 * assistant using IVoiceInteractionManagerService + Google App warm-up (Gesture Search pattern)
 * and AssistTriggerActivity.showAssist (VXM pattern), with Wireless ADB fallback.
 */
class CircleToSearchTrigger(
    private val context: Context,
    private val shell: ShellExecutor,
) {
    suspend fun trigger(mode: TriggerMode): TriggerResult = withContext(Dispatchers.IO) {
        val result = when (mode) {
            TriggerMode.CIRCLE_TO_SEARCH -> {
                val cts = triggerNativeCircleToSearch(entryPoint = 1)
                if (cts is TriggerResult.Success) cts else launchGoogleLensScreenSearch()
            }
            TriggerMode.GEMINI_OVERLAY -> launchGeminiOverlay()
        }
        if (result is TriggerResult.Failure) {
            withContext(Dispatchers.Main) {
                Toast.makeText(context, result.reason, Toast.LENGTH_SHORT).show()
            }
        }
        result
    }

    @SuppressLint("PrivateApi")
    private fun triggerNativeCircleToSearch(entryPoint: Int = 1): TriggerResult {
        ensureGoogleVoiceInteraction(context)
        warmUpGoogleApp(context)
        val bundle = Bundle().apply {
            putLong("invocation_time_ms", SystemClock.elapsedRealtime())
            putInt("omni.entry_point", entryPoint)
            putBoolean("micts_trigger", true)
        }
        val ok = showVoiceSession(bundle, flags = 7, tag = null) ||
            showVoiceSession(bundle, flags = 7, tag = "hyperOS_home") ||
            showVoiceSession(bundle, flags = 3, tag = "hyperOS_home") ||
            launchContextualSearchActivity(entryPoint)
        return if (ok) {
            TriggerResult.Success("Circle to Search")
        } else {
            TriggerResult.Failure("Circle to Search trả về false")
        }
    }

    private fun launchContextualSearchActivity(entryPoint: Int): Boolean {
        val components = listOf(
            "com.google.android.apps.search.omnient.OmnientActivity",
            "com.google.android.apps.search.lens.assistant.LensLauncherActivity",
            null,
        )
        return components.any { cls ->
            val intent = Intent("android.app.contextualsearch.action.LAUNCH_CONTEXTUAL_SEARCH").apply {
                if (cls != null) {
                    setClassName(HonorAssistantController.GOOGLE_PACKAGE, cls)
                } else {
                    setPackage(HonorAssistantController.GOOGLE_PACKAGE)
                }
                putExtra("android.app.contextualsearch.extra.ENTRYPOINT", 9)
                putExtra("omni.entry_point", entryPoint)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION)
            }
            runCatching {
                context.startActivity(intent)
                true
            }.getOrDefault(false)
        }
    }

    private suspend fun launchGeminiOverlay(): TriggerResult {
        ensureGoogleVoiceInteraction(context)
        warmUpGoogleApp(context)
        val bundle = Bundle().apply {
            putLong("invocation_time_ms", SystemClock.elapsedRealtime())
            putInt("invocation_type", 7)
            putString("invocation_source", "POWER_LONG_PRESS")
            putBoolean("request_assist_structure", true)
            putBoolean("request_assist_screenshot", true)
        }
        if (showVoiceSession(bundle, flags = 3, tag = "hyperOS_home")) {
            return TriggerResult.Success("Google Gemini")
        }

        val bridgeOk = withContext(Dispatchers.Main) { AssistTriggerActivity.launch(context) }
        if (bridgeOk) {
            return TriggerResult.Success("Google Gemini")
        }

        val res = shell.exec("input keyevent 219")
        return if (res.isSuccess && !res.output.contains("Error", ignoreCase = true)) {
            TriggerResult.Success("Google Gemini Overlay")
        } else {
            TriggerResult.Failure(res.output.ifBlank { "Không mở được Gemini — kiểm tra Google Assistant" })
        }
    }

    /**
     * Launches Google Assistant / Gemini in voice-listening mode ("Ok Google") via translucent
     * AssistTriggerActivity.showAssist(invocation_type = 6), matching VXM's reliable path.
     */
    suspend fun triggerVoiceAssistant(): TriggerResult = withContext(Dispatchers.IO) {
        ensureGoogleVoiceInteraction(context)
        warmUpGoogleApp(context)
        val bridgeOk = withContext(Dispatchers.Main) { AssistTriggerActivity.launch(context) }
        if (bridgeOk) {
            return@withContext TriggerResult.Success("Google Assistant")
        }

        val res = shell.exec("input keyevent 219")
        if (res.isSuccess && !res.output.contains("Error", ignoreCase = true)) {
            TriggerResult.Success("Google Assistant (ADB)")
        } else {
            TriggerResult.Failure("Không mở được Google Assistant — kiểm tra Google App đã cài chưa")
        }
    }

    @SuppressLint("PrivateApi")
    private fun showVoiceSession(bundle: Bundle, flags: Int, tag: String?): Boolean {
        return runCatching {
            HiddenApiBypass.addHiddenApiExemptions("")
            val iVimsClass = cachedVisClass ?: Class.forName("com.android.internal.app.IVoiceInteractionManagerService")
                .also { cachedVisClass = it }
            val vims = cachedVisStub ?: run {
                val vis = Class.forName("android.os.ServiceManager")
                    .getMethod("getService", String::class.java)
                    .invoke(null, "voiceinteraction") as? IBinder ?: return false
                Class.forName("com.android.internal.app.IVoiceInteractionManagerService\$Stub")
                    .getMethod("asInterface", IBinder::class.java)
                    .invoke(null, vis)?.also { cachedVisStub = it } ?: return false
            }

            val ok4 = runCatching {
                HiddenApiBypass.invoke(
                    iVimsClass,
                    vims,
                    "showSessionFromSession",
                    null,
                    bundle,
                    flags,
                    tag,
                ) as? Boolean == true
            }.getOrDefault(false)
            if (ok4) return true

            runCatching {
                HiddenApiBypass.invoke(
                    iVimsClass,
                    vims,
                    "showSessionFromSession",
                    null,
                    bundle,
                    flags,
                ) as? Boolean == true
            }.getOrDefault(false)
        }.getOrElse { err ->
            cachedVisStub = null
            Log.w(TAG, "showVoiceSession failed: ${err.message}")
            false
        }
    }

    private suspend fun launchGoogleLensScreenSearch(): TriggerResult {
        val extCache = context.externalCacheDir ?: return launchGeminiOverlay()
        if (!extCache.exists()) extCache.mkdirs()
        val screenshotFile = File(extCache, "magickit_screen.png")
        val path = screenshotFile.absolutePath

        val cap = shell.exec("screencap -p \"$path\"")
        if (!cap.isSuccess || !screenshotFile.exists() || screenshotFile.length() == 0L) {
            val gemini = launchGeminiOverlay()
            return if (gemini is TriggerResult.Success) gemini
            else TriggerResult.Failure("Chụp màn hình thất bại — kiểm tra Wireless ADB trong MagicKit")
        }

        return withContext(Dispatchers.Main) {
            val uri: Uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                screenshotFile,
            )

            val targets = listOf(
                "com.google.android.apps.search.lens.LensShareEntryPointActivity",
                "com.google.android.apps.lens.SearchImageActivity",
                null,
            )
            for (activityName in targets) {
                val shareIntent = Intent(Intent.ACTION_SEND).apply {
                    type = "image/png"
                    if (activityName != null) {
                        setClassName(HonorAssistantController.GOOGLE_PACKAGE, activityName)
                    } else {
                        setPackage(HonorAssistantController.GOOGLE_PACKAGE)
                    }
                    putExtra(Intent.EXTRA_STREAM, uri)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                context.grantUriPermission(
                    HonorAssistantController.GOOGLE_PACKAGE,
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION,
                )
                val ok = runCatching {
                    context.startActivity(shareIntent)
                    true
                }.getOrDefault(false)
                if (ok) {
                    return@withContext TriggerResult.Success("Google Lens (Màn hình)")
                }
            }

            TriggerResult.Failure("Không mở được Google Lens")
        }
    }

    companion object {
        private const val TAG = "MagicKitCTS"
        private val mainHandler = Handler(Looper.getMainLooper())

        @Volatile
        private var lastWarmUpMs: Long = 0L
        @Volatile
        private var cachedVisClass: Class<*>? = null
        @Volatile
        private var cachedVisStub: Any? = null

        /**
         * Self-heals voice_interaction_service back to Google if MagicOS reset it after reboot
         * and WRITE_SECURE_SETTINGS was previously granted (EasyTap Omnient pattern).
         */
        fun ensureGoogleVoiceInteraction(context: Context) {
            runCatching {
                val resolver = context.contentResolver
                val current = Settings.Secure.getString(resolver, "voice_interaction_service")
                if (current == null || !current.contains(HonorAssistantController.GOOGLE_PACKAGE)) {
                    Settings.Secure.putString(
                        resolver,
                        "voice_interaction_service",
                        HonorAssistantController.GOOGLE_VIS,
                    )
                }
            }
        }

        /**
         * Wakes Google App processes if MagicOS froze them in the background (Gesture Search + EasyTap pattern).
         */
        fun warmUpGoogleApp(context: Context) {
            val now = SystemClock.elapsedRealtime()
            if (now - lastWarmUpMs < 4_000L) return
            lastWarmUpMs = now

            val appCtx = context.applicationContext
            val resolver = appCtx.contentResolver
            listOf(
                "com.google.android.googlequicksearchbox.GoogleAppProvider",
                "com.google.android.googlequicksearchbox.GsaPublicContentProvider",
                "com.google.android.googlequicksearchbox.AudioProvider",
            ).forEach { authority ->
                runCatching {
                    resolver.acquireUnstableContentProviderClient(authority)?.close()
                }
            }

            runCatching {
                val conn = object : ServiceConnection {
                    override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
                        runCatching { appCtx.unbindService(this) }
                    }
                    override fun onServiceDisconnected(name: ComponentName?) = Unit
                }
                val bindIntent = Intent("com.google.android.ssb.action.SSB_SERVICE")
                    .setPackage(HonorAssistantController.GOOGLE_PACKAGE)
                if (appCtx.bindService(bindIntent, conn, Context.BIND_AUTO_CREATE or Context.BIND_ABOVE_CLIENT)) {
                    mainHandler.postDelayed({ runCatching { appCtx.unbindService(conn) } }, 250L)
                }
            }

            runCatching {
                appCtx.sendBroadcast(
                    Intent("com.google.android.googlequicksearchbox.ACTION_WAKEUP")
                        .setPackage(HonorAssistantController.GOOGLE_PACKAGE)
                        .addFlags(Intent.FLAG_INCLUDE_STOPPED_PACKAGES),
                )
            }
        }
    }
}
