package com.rustpanel.app.data

import android.content.Context
import android.os.Handler
import android.os.Looper
import com.rustpanel.app.security.UsbTokenStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import java.util.concurrent.TimeUnit

enum class ConnectionStatus {
    CONNECTING,
    CONNECTED,
    WAITING_USB,
    UNAUTHORIZED
}

data class DashboardState(
    val status: ConnectionStatus = ConnectionStatus.CONNECTING,
    val snapshot: MetricsSnapshot? = null,
    val cpuHistory: List<Float> = emptyList(),
    val gpuHistory: List<Float> = emptyList(),
    val rxHistory: List<Float> = emptyList(),
    val txHistory: List<Float> = emptyList(),
    val lastError: String? = null
)

/**
 * Bidirectional OkHttp WebSocket client connecting strictly to `ws://127.0.0.1:18765/ws`
 * over the USB `adb reverse` tunnel with automatic reconnect and low-latency media/audio commands.
 */
class MetricsClient(
    private val context: Context,
    private val port: Int = DEFAULT_PORT
) {
    private val json = Json { ignoreUnknownKeys = true }
    private val mainHandler = Handler(Looper.getMainLooper())
    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(2, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .pingInterval(15, TimeUnit.SECONDS)
        .build()

    private val _state = MutableStateFlow(DashboardState())
    val state: StateFlow<DashboardState> = _state.asStateFlow()

    @Volatile
    private var started = false
    @Volatile
    private var activeSocket: WebSocket? = null
    private var retryDelayMs = MIN_RETRY_MS
    private var lastVolumeSentAt = 0L

    private val reconnectRunnable = Runnable {
        if (started) connect()
    }

    fun start() {
        if (started) return
        started = true
        retryDelayMs = MIN_RETRY_MS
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
        // Optimistic update for responsive studio fader feel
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

    private fun connect() {
        if (!started) return
        activeSocket?.cancel()

        val token = UsbTokenStore.getOrCreate(context)
        val request = Request.Builder()
            .url("ws://127.0.0.1:$port/ws")
            .header("Authorization", "Bearer $token")
            .build()

        _state.update {
            if (it.status == ConnectionStatus.CONNECTED) it
            else it.copy(status = ConnectionStatus.CONNECTING)
        }

        activeSocket = httpClient.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                retryDelayMs = MIN_RETRY_MS
                _state.update { it.copy(status = ConnectionStatus.CONNECTED, lastError = null) }
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                val parsed = runCatching { json.decodeFromString<MetricsSnapshot>(text) }.getOrNull() ?: return
                _state.update { prev ->
                    val gpuUsage = parsed.gpus.firstOrNull()?.usagePct
                    prev.copy(
                        status = ConnectionStatus.CONNECTED,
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
                scheduleReconnect(ConnectionStatus.WAITING_USB, null)
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                if (activeSocket === webSocket) activeSocket = null
                val status = if (response?.code == 401) {
                    ConnectionStatus.UNAUTHORIZED
                } else {
                    ConnectionStatus.WAITING_USB
                }
                val err = if (response?.code == 401) {
                    "Syncing USB auth token..."
                } else {
                    t.message
                }
                scheduleReconnect(status, err)
            }
        })
    }

    private fun scheduleReconnect(status: ConnectionStatus, error: String?) {
        if (!started) return
        _state.update { it.copy(status = status, lastError = error) }
        mainHandler.removeCallbacks(reconnectRunnable)
        val wait = retryDelayMs
        retryDelayMs = (retryDelayMs * 2).coerceAtMost(MAX_RETRY_MS)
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
        private const val MAX_RETRY_MS = 5_000L
    }
}
