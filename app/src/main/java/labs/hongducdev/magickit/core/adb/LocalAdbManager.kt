package labs.hongducdev.magickit.core.adb

import android.content.Context
import android.os.Build
import io.github.muntashirakon.adb.AbsAdbConnectionManager
import io.github.muntashirakon.adb.AdbPairingRequiredException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.conscrypt.Conscrypt
import java.security.PrivateKey
import java.security.Security
import java.security.cert.Certificate
import java.util.concurrent.TimeUnit

class LocalAdbManager private constructor(
    private val appContext: Context,
) : ShellExecutor {

    private val keyManager = AdbKeyManager(appContext)
    private val mutex = Mutex()

    private val _state = MutableStateFlow<AdbConnectionState>(AdbConnectionState.Disconnected)
    val state: StateFlow<AdbConnectionState> = _state.asStateFlow()

    private val manager: AbsAdbConnectionManager by lazy {
        ensureConscryptInstalled()
        object : AbsAdbConnectionManager() {
            init {
                setApi(Build.VERSION.SDK_INT)
                setTimeout(6, TimeUnit.SECONDS)
                setThrowOnUnauthorised(true)
            }

            override fun getPrivateKey(): PrivateKey = keyManager.getOrCreate().first

            override fun getCertificate(): Certificate = keyManager.getOrCreate().second

            override fun getDeviceName(): String = "MagicKit"
        }
    }

    private fun ensureConscryptInstalled() {
        runCatching {
            if (Security.getProvider("Conscrypt") == null) {
                Security.insertProviderAt(Conscrypt.newProvider(), 1)
            }
        }
    }

    suspend fun pair(host: String, port: Int, pairingCode: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            mutex.withLock {
                _state.value = AdbConnectionState.Pairing
                runCatching {
                    withTimeout(12_000L) {
                        val targetHost = host.trim().ifBlank { "127.0.0.1" }
                        val ok = manager.pair(targetHost, port, pairingCode.trim())
                        if (!ok) error("Ghép nối thất bại — kiểm tra lại mã 6 số và cổng")
                    }
                }.onFailure { err ->
                    _state.value = AdbConnectionState.Error(err.message ?: "Lỗi ghép nối không dây (hết thời gian chờ)")
                }
            }
        }

    suspend fun autoConnect(timeoutMs: Long = 5_000L): Result<Unit> =
        withContext(Dispatchers.IO) {
            mutex.withLock {
                if (manager.isConnected) {
                    _state.value = AdbConnectionState.Connected(manager.hostAddress ?: "localhost")
                    return@withLock Result.success(Unit)
                }
                _state.value = AdbConnectionState.Connecting
                try {
                    val connected = withTimeout(timeoutMs + 4_000L) {
                        manager.autoConnect(appContext, timeoutMs)
                    }
                    if (connected && manager.isConnected) {
                        _state.value = AdbConnectionState.Connected(manager.hostAddress ?: "localhost")
                        Result.success(Unit)
                    } else {
                        _state.value = AdbConnectionState.Disconnected
                        Result.failure(IllegalStateException("Không tìm thấy dịch vụ Gỡ lỗi không dây. Hãy bật Gỡ lỗi không dây trong Tùy chọn nhà phát triển."))
                    }
                } catch (_: AdbPairingRequiredException) {
                    _state.value = AdbConnectionState.PairingRequired
                    Result.failure(IllegalStateException("Cần ghép nối Wireless Debugging trước."))
                } catch (e: Exception) {
                    _state.value = AdbConnectionState.Error(e.message ?: "Không thể kết nối Wireless ADB")
                    Result.failure(e)
                }
            }
        }

    suspend fun connectDirect(host: String, port: Int): Result<Unit> =
        withContext(Dispatchers.IO) {
            mutex.withLock {
                _state.value = AdbConnectionState.Connecting
                try {
                    val connected = manager.connect(host.trim(), port)
                    if (connected && manager.isConnected) {
                        _state.value = AdbConnectionState.Connected("$host:$port")
                        Result.success(Unit)
                    } else {
                        _state.value = AdbConnectionState.Disconnected
                        Result.failure(IllegalStateException("Kết nối tới $host:$port không thành công."))
                    }
                } catch (_: AdbPairingRequiredException) {
                    _state.value = AdbConnectionState.PairingRequired
                    Result.failure(IllegalStateException("Thiết bị chưa được ghép nối với MagicKit."))
                } catch (e: Exception) {
                    _state.value = AdbConnectionState.Error(e.message ?: "Lỗi kết nối $host:$port")
                    Result.failure(e)
                }
            }
        }

    suspend fun disconnect() =
        withContext(Dispatchers.IO) {
            mutex.withLock {
                runCatching { manager.disconnect() }
                _state.value = AdbConnectionState.Disconnected
            }
        }

    override suspend fun exec(command: String): AdbShellResult =
        withContext(Dispatchers.IO) {
            mutex.withLock {
                if (!manager.isConnected) {
                    val ok = runCatching { manager.autoConnect(appContext, 4_000L) }.getOrDefault(false)
                    if (!ok || !manager.isConnected) {
                        _state.value = AdbConnectionState.Disconnected
                        return@withLock AdbShellResult(
                            exitCode = -1,
                            output = "Chưa kết nối Wireless ADB",
                        )
                    }
                    _state.value = AdbConnectionState.Connected(manager.hostAddress ?: "localhost")
                }

                try {
                    val wrapped = ShellExitParser.wrapCommand(command)
                    val rawOutput = withTimeout(10_000L) {
                        manager.openStream("shell:$wrapped").use { stream ->
                            val input = stream.openInputStream()
                            val sb = StringBuilder()
                            val buf = ByteArray(4096)
                            while (!stream.isClosed) {
                                val count = try {
                                    input.read(buf)
                                } catch (eof: java.io.IOException) {
                                    // libadb-android throws IOException("Stream closed.") on normal stream EOF
                                    if (stream.isClosed || eof.message?.contains("closed", ignoreCase = true) == true) {
                                        -1
                                    } else {
                                        throw eof
                                    }
                                }
                                if (count <= 0) break
                                sb.append(String(buf, 0, count, Charsets.UTF_8))
                                if (sb.contains(ShellExitParser.SENTINEL)) {
                                    val tail = sb.substring(sb.lastIndexOf(ShellExitParser.SENTINEL))
                                    if (tail.contains('\n')) break
                                }
                            }
                            sb.toString()
                        }
                    }
                    _state.value = AdbConnectionState.Connected(manager.hostAddress ?: "localhost")
                    ShellExitParser.parse(rawOutput)
                } catch (e: Exception) {
                    if (!manager.isConnected) {
                        runCatching { manager.disconnect() }
                        _state.value = AdbConnectionState.Error(e.message ?: "Mất kết nối ADB")
                    }
                    AdbShellResult(exitCode = -1, output = e.message ?: "Lỗi chạy lệnh ADB")
                }
            }
        }

    companion object {
        @Volatile
        private var instance: LocalAdbManager? = null

        fun getInstance(context: Context): LocalAdbManager =
            instance ?: synchronized(this) {
                instance ?: LocalAdbManager(context.applicationContext).also { instance = it }
            }
    }
}
