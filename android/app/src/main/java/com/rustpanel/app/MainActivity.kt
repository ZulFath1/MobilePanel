package com.rustpanel.app

import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.rustpanel.app.data.MetricsClient
import com.rustpanel.app.ui.DashboardScreen
import com.rustpanel.app.ui.RustPanelTheme
import kotlinx.coroutines.delay

class MainActivity : ComponentActivity() {

    private lateinit var metricsClient: MetricsClient
    private val lastTouchAt = mutableLongStateOf(System.currentTimeMillis())

    override fun onUserInteraction() {
        super.onUserInteraction()
        lastTouchAt.longValue = System.currentTimeMillis()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enterImmersiveMode()

        metricsClient = MetricsClient(applicationContext)
        val displayPrefs = getSharedPreferences("rustpanel_display", MODE_PRIVATE)

        setContent {
            val state by metricsClient.state.collectAsState()
            // Default ON so the 2nd screen stays awake, while Auto-Dim (10s) protects the OLED panel
            var keepScreenOn by remember { mutableStateOf(displayPrefs.getBoolean("keep_screen_on_v2", true)) }
            // Default ON: automatically dims screen after 10s without touch to protect OLED display
            var autoDimEnabled by remember { mutableStateOf(displayPrefs.getBoolean("auto_dim_10s", true)) }
            var isIdleDimmed by remember { mutableStateOf(false) }

            val touchTick = lastTouchAt.longValue

            LaunchedEffect(touchTick, autoDimEnabled) {
                isIdleDimmed = false
                if (autoDimEnabled) {
                    delay(AUTO_DIM_DELAY_MS)
                    isIdleDimmed = true
                }
            }

            LaunchedEffect(keepScreenOn) {
                displayPrefs.edit().putBoolean("keep_screen_on_v2", keepScreenOn).apply()
                if (keepScreenOn) {
                    window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                } else {
                    window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                }
            }

            LaunchedEffect(autoDimEnabled, isIdleDimmed) {
                displayPrefs.edit().putBoolean("auto_dim_10s", autoDimEnabled).apply()
                val lp = window.attributes
                lp.screenBrightness = if (autoDimEnabled && isIdleDimmed) {
                    0.04f
                } else {
                    WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
                }
                window.attributes = lp
            }

            RustPanelTheme {
                DashboardScreen(
                    state = state,
                    keepScreenOn = keepScreenOn,
                    autoDimEnabled = autoDimEnabled,
                    isDimmedNow = autoDimEnabled && isIdleDimmed,
                    onToggleKeepScreenOn = { keepScreenOn = !keepScreenOn },
                    onToggleAutoDim = { autoDimEnabled = !autoDimEnabled },
                    onMediaAction = { action -> metricsClient.sendMediaAction(action) },
                    onVolumeChange = { level, force -> metricsClient.sendVolume(level, force) },
                    onToggleMute = { metricsClient.toggleMute() },
                    onToggleMicMute = { metricsClient.toggleMicMute() },
                    onAppVolume = { pid, level, force -> metricsClient.sendAppVolume(pid, level, force) },
                    onToggleAppMute = { pid -> metricsClient.toggleAppMute(pid) },
                    onKillProcess = { pid -> metricsClient.killProcess(pid) },
                    onMouseMove = { dx, dy -> metricsClient.sendMouseMove(dx, dy) },
                    onMouseClick = { btn -> metricsClient.sendMouseClick(btn) },
                    onMouseButton = { btn, down -> metricsClient.sendMouseButton(btn, down) },
                    onMouseScroll = { dx, dy -> metricsClient.sendMouseScroll(dx, dy) },
                    onKeyText = { text -> metricsClient.sendKeyText(text) },
                    onKeyPress = { key -> metricsClient.sendKeyPress(key) },
                    onHotkey = { keys -> metricsClient.sendHotkey(keys) },
                    onQuickAction = { action -> metricsClient.sendQuickAction(action) },
                    onLaunchApp = { app -> metricsClient.launchApp(app) },
                    onSendClipboard = { text, paste -> metricsClient.sendClipboard(text, paste) },
                    onBrightness = { level, force -> metricsClient.sendBrightness(level, force) },
                    onPowerTimer = { action, mins -> metricsClient.sendPowerTimer(action, mins) },
                    onSaveWifi = { host, port, code -> metricsClient.saveWifiConfig(host, port, code) },
                    onClearWifi = { metricsClient.clearWifiConfig() }
                )
            }
        }
    }

    override fun onStart() {
        super.onStart()
        lastTouchAt.longValue = System.currentTimeMillis()
        metricsClient.start()
    }

    override fun onStop() {
        metricsClient.stop()
        super.onStop()
    }

    override fun onDestroy() {
        metricsClient.destroy()
        super.onDestroy()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            enterImmersiveMode()
            lastTouchAt.longValue = System.currentTimeMillis()
        }
    }

    private fun enterImmersiveMode() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        val controller = WindowInsetsControllerCompat(window, window.decorView)
        controller.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller.hide(WindowInsetsCompat.Type.systemBars())
    }

    companion object {
        private const val AUTO_DIM_DELAY_MS = 10_000L
    }
}
