package com.rustpanel.app.data

import android.content.Context
import android.os.Handler
import android.os.Looper
import com.rustpanel.app.security.UsbTokenStore
import com.rustpanel.app.security.WifiConfig
import com.rustpanel.app.security.WifiConfigStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import java.util.concurrent.TimeUnit

enum class ConnectionStatus {
    CONNECTING,
    CONNECTED,
    WAITING,
    UNAUTHORIZED
}

enum class TransportMode {
    NONE,
    USB,
    WIFI
}

data class DashboardState(
    val status: ConnectionStatus = ConnectionStatus.CONNECTING,
    val transport: TransportMode = TransportMode.NONE,
    val wifiConfig: WifiConfig? = null,
    val snapshot: MetricsSnapshot? = null,
    val cpuHistory: List<Float> = emptyList(),
    val gpuHistory: List<Float> = emptyList(),
    val rxHistory: List<Float> = emptyList(),
    val txHistory: List<Float> = emptyList(),
    val lastError: String? = null
)

/**
 * Hybrid USB-first + Private-LAN Wi-Fi fallback OkHttp WebSocket client.
 * Never connects to any public internet address.
 */
class MetricsClient(
    private val context: Context,
    private val usbPort: Int = DEFAULT_PORT
) {
    private val json = Json { ignoreUnknownKeys = true }
    private val mainHandler = Handler(Looper.getMainLooper())
    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(1500, TimeUnit.MILLISECONDS)
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .pingInterval(15, TimeUnit.SECONDS)
        .build()

    private val _state = MutableStateFlow(
        DashboardState(wifiConfig = WifiConfigStore.load(context))
    )
    val state: StateFlow<DashboardState> = _state.asStateFlow()

    @Volatile
    private var started = false
    @Volatile
    private var activeSocket: WebSocket? = null
    private var retryDelayMs = MIN_RETRY_MS
    private var lastVolumeSentAt = 0L
    private var lastAppVolumeSentAt = 0L
    private var lastBrightnessSentAt = 0L
    private var preferWifiNext = false

    private val reconnectRunnable = Runnable {
        if (started) connect()
    }

    fun start() {
        if (started) return
        started = true
        retryDelayMs = MIN_RETRY_MS
        preferWifiNext = false
        connect()
    }

    fun stop() {
        started = false
        mainHandler.removeCallbacks(reconnectRunnable)
        activeSocket?.close(1000, "paused")
        activeSocket = null
    }

    fun destroy() {
        stop()
        httpClient.dispatcher.executorService.shutdown()
        httpClient.connectionPool.evictAll()
    }

    fun saveWifiConfig(host: String, port: Int, pairCode: String): String? {
        val err = WifiConfigStore.save(context, host, port, pairCode)
        if (err != null) return err
        val loaded = WifiConfigStore.load(context)
        _state.update { it.copy(wifiConfig = loaded, lastError = null) }
        preferWifiNext = true
        retryDelayMs = MIN_RETRY_MS
        if (started) {
            mainHandler.removeCallbacks(reconnectRunnable)
            connect()
        }
        return null
    }

    fun clearWifiConfig() {
        WifiConfigStore.clear(context)
        _state.update { it.copy(wifiConfig = null) }
        preferWifiNext = false
        if (started && _state.value.transport == TransportMode.WIFI) {
            mainHandler.removeCallbacks(reconnectRunnable)
            connect()
        }
    }

    fun sendMediaAction(action: String) {
        if (action !in setOf("play_pause", "next", "prev")) return
        activeSocket?.send("""{"cmd":"media","action":"$action"}""")
        if (action == "play_pause") {
            _state.update { prev ->
                val snap = prev.snapshot ?: return@update prev
                val m = snap.media ?: return@update prev
                prev.copy(snapshot = snap.copy(media = m.copy(playing = !m.playing)))
            }
        }
    }

    fun sendVolume(level: Int, force: Boolean = false) {
        val clamped = level.coerceIn(0, 100)
        _state.update { prev ->
            val snap = prev.snapshot ?: return@update prev
            val current = snap.audio ?: AudioInfo()
            prev.copy(
                snapshot = snap.copy(
                    audio = current.copy(
                        volumePct = clamped,
                        muted = if (clamped > 0) false else current.muted
                    )
                )
            )
        }
        val now = android.os.SystemClock.elapsedRealtime()
        if (!force && now - lastVolumeSentAt < 40L) return
        lastVolumeSentAt = now
        activeSocket?.send("""{"cmd":"volume","level":$clamped}""")
    }

    fun toggleMute() {
        activeSocket?.send("""{"cmd":"mute","muted":null}""")
        _state.update { prev ->
            val snap = prev.snapshot ?: return@update prev
            val current = snap.audio ?: return@update prev
            prev.copy(snapshot = snap.copy(audio = current.copy(muted = !current.muted)))
        }
    }

    fun killProcess(pid: Int) {
        if (pid <= 4) return
        activeSocket?.send("""{"cmd":"kill_process","pid":$pid}""")
    }

    fun sendMouseMove(dx: Int, dy: Int) {
        if (dx == 0 && dy == 0) return
        val cx = dx.coerceIn(-400, 400)
        val cy = dy.coerceIn(-400, 400)
        activeSocket?.send("""{"cmd":"mouse_move","dx":$cx,"dy":$cy}""")
    }

    fun sendMouseClick(button: String) {
        if (button !in setOf("left", "right", "middle")) return
        activeSocket?.send("""{"cmd":"mouse_click","button":"$button"}""")
    }

    fun sendMouseButton(button: String, down: Boolean) {
        if (button !in setOf("left", "right", "middle")) return
        activeSocket?.send("""{"cmd":"mouse_button","button":"$button","down":$down}""")
    }

    fun sendMouseScroll(dx: Int, dy: Int) {
        if (dx == 0 && dy == 0) return
        val cx = dx.coerceIn(-1200, 1200)
        val cy = dy.coerceIn(-1200, 1200)
        activeSocket?.send("""{"cmd":"mouse_scroll","dx":$cx,"dy":$cy}""")
    }

    fun sendKeyText(text: String) {
        if (text.isEmpty()) return
        val payload = buildJsonObject {
            put("cmd", "key_text")
            put("text", text.take(512))
        }.toString()
        activeSocket?.send(payload)
    }

    fun sendKeyPress(key: String) {
        val payload = buildJsonObject {
            put("cmd", "key_press")
            put("key", key)
        }.toString()
        activeSocket?.send(payload)
    }

    fun sendHotkey(keys: List<String>) {
        if (keys.isEmpty()) return
        val payload = buildJsonObject {
            put("cmd", "hotkey")
            put("keys", JsonArray(keys.map { JsonPrimitive(it) }))
        }.toString()
        activeSocket?.send(payload)
    }

    fun sendQuickAction(action: String) {
        val payload = buildJsonObject {
            put("cmd", "quick_action")
            put("action", action)
        }.toString()
        activeSocket?.send(payload)
        if (action == "mic_mute") {
            _state.update { prev ->
                val snap = prev.snapshot ?: return@update prev
                val a = snap.audio ?: return@update prev
                val nextMic = !(a.micMuted ?: false)
                prev.copy(snapshot = snap.copy(audio = a.copy(micMuted = nextMic)))
            }
        }
    }

    fun launchApp(app: String) {
        val payload = buildJsonObject {
            put("cmd", "launch_app")
            put("app", app)
        }.toString()
        activeSocket?.send(payload)
    }

    fun toggleMicMute() {
        sendQuickAction("mic_mute")
    }

    fun sendAppVolume(pid: Int, level: Int, force: Boolean = false) {
        val clamped = level.coerceIn(0, 100)
        _state.update { prev ->
            val snap = prev.snapshot ?: return@update prev
            val updated = snap.audioSessions.map { s ->
                if (s.pid == pid) s.copy(volumePct = clamped, muted = if (clamped > 0) false else s.muted) else s
            }
            prev.copy(snapshot = snap.copy(audioSessions = updated))
        }
        val now = android.os.SystemClock.elapsedRealtime()
        if (!force && now - lastAppVolumeSentAt < 45L) return
        lastAppVolumeSentAt = now
        activeSocket?.send("""{"cmd":"app_volume","pid":$pid,"level":$clamped}""")
    }

    fun toggleAppMute(pid: Int) {
        activeSocket?.send("""{"cmd":"app_mute","pid":$pid,"muted":null}""")
        _state.update { prev ->
            val snap = prev.snapshot ?: return@update prev
            val updated = snap.audioSessions.map { s ->
                if (s.pid == pid) s.copy(muted = !s.muted) else s
            }
            prev.copy(snapshot = snap.copy(audioSessions = updated))
        }
    }

    fun sendClipboard(text: String, paste: Boolean = false) {
        if (text.isEmpty()) return
        val payload = buildJsonObject {
            put("cmd", "clipboard_set")
            put("text", text.take(8192))
            put("paste", paste)
        }.toString()
        activeSocket?.send(payload)
    }

    fun sendBrightness(level: Int, force: Boolean = false) {
        val clamped = level.coerceIn(0, 100)
        _state.update { prev ->
            val snap = prev.snapshot ?: return@update prev
            prev.copy(snapshot = snap.copy(brightnessPct = clamped))
        }
        val now = android.os.SystemClock.elapsedRealtime()
        if (!force && now - lastBrightnessSentAt < 70L) return
        lastBrightnessSentAt = now
        activeSocket?.send("""{"cmd":"brightness","level":$clamped}""")
    }

    fun sendPowerTimer(action: String, minutes: Int = 0) {
        val payload = buildJsonObject {
            put("cmd", "power_timer")
            put("action", action)
            put("minutes", minutes.coerceIn(0, 360))
        }.toString()
        activeSocket?.send(payload)
    }

    private fun connect() {
        if (!started) return
        activeSocket?.cancel()

        val wifi = WifiConfigStore.load(context)
        val useWifi = preferWifiNext && wifi != null
        val attemptedTransport = if (useWifi) TransportMode.WIFI else TransportMode.USB
        val url = if (useWifi) "ws://${wifi!!.host}:${wifi.port}/ws" else "ws://127.0.0.1:$usbPort/ws"
        val bearer = if (useWifi) wifi!!.pairCode else UsbTokenStore.getOrCreate(context)

        val request = Request.Builder()
            .url(url)
            .header("Authorization", "Bearer $bearer")
            .build()

        _state.update {
            if (it.status == ConnectionStatus.CONNECTED) it
            else it.copy(status = ConnectionStatus.CONNECTING)
        }

        activeSocket = httpClient.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                retryDelayMs = MIN_RETRY_MS
                _state.update {
                    it.copy(
                        status = ConnectionStatus.CONNECTED,
                        transport = attemptedTransport,
                        lastError = null
                    )
                }
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                val parsed = runCatching { json.decodeFromString<MetricsSnapshot>(text) }.getOrNull() ?: return
                _state.update { prev ->
                    val gpuUsage = parsed.gpus.firstOrNull()?.usagePct
                    prev.copy(
                        status = ConnectionStatus.CONNECTED,
                        transport = attemptedTransport,
                        snapshot = parsed,
                        cpuHistory = appendBounded(prev.cpuHistory, parsed.cpu.usagePct),
                        gpuHistory = if (gpuUsage != null) appendBounded(prev.gpuHistory, gpuUsage) else prev.gpuHistory,
                        rxHistory = appendBounded(prev.rxHistory, parsed.network.rxBps.toFloat()),
                        txHistory = appendBounded(prev.txHistory, parsed.network.txBps.toFloat()),
                        lastError = null
                    )
                }
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                if (activeSocket === webSocket) activeSocket = null
                scheduleReconnect(ConnectionStatus.WAITING, null, attemptedTransport)
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                if (activeSocket === webSocket) activeSocket = null
                val status = if (response?.code == 401) {
                    ConnectionStatus.UNAUTHORIZED
                } else {
                    ConnectionStatus.WAITING
                }
                val err = when {
                    response?.code == 401 && attemptedTransport == TransportMode.WIFI ->
                        "Wrong Wi-Fi Pair Code — check PC System Tray"
                    response?.code == 401 ->
                        "Syncing USB auth token..."
                    attemptedTransport == TransportMode.WIFI ->
                        "Wi-Fi unreachable (${wifi?.host}) — check PC Firewall / same Wi-Fi"
                    else -> t.message
                }
                scheduleReconnect(status, err, attemptedTransport)
            }
        })
    }

    private fun scheduleReconnect(status: ConnectionStatus, error: String?, failedTransport: TransportMode) {
        if (!started) return
        val hasWifi = WifiConfigStore.load(context) != null
        // Alternate USB <-> Wi-Fi quickly when Wi-Fi is configured
        val immediateFailover = hasWifi && failedTransport == TransportMode.USB
        preferWifiNext = if (hasWifi) failedTransport == TransportMode.USB else false

        _state.update {
            it.copy(
                status = status,
                transport = TransportMode.NONE,
                lastError = if (immediateFailover) null else error
            )
        }
        mainHandler.removeCallbacks(reconnectRunnable)
        val wait = if (immediateFailover) 200L else retryDelayMs
        if (!immediateFailover) {
            retryDelayMs = (retryDelayMs * 2).coerceAtMost(MAX_RETRY_MS)
        }
        mainHandler.postDelayed(reconnectRunnable, wait)
    }

    private fun appendBounded(list: List<Float>, value: Float): List<Float> {
        val next = if (list.size >= HISTORY_SIZE) list.drop(1) else list
        return next + value
    }

    companion object {
        const val DEFAULT_PORT = 18765
        private const val HISTORY_SIZE = 48
        private const val MIN_RETRY_MS = 1_000L
        private const val MAX_RETRY_MS = 4_000L
    }
}
