package com.rustpanel.app

import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.rustpanel.app.data.MetricsClient
import com.rustpanel.app.ui.DashboardScreen
import com.rustpanel.app.ui.RustPanelTheme

class MainActivity : ComponentActivity() {

    private lateinit var metricsClient: MetricsClient

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enterImmersiveMode()

        metricsClient = MetricsClient(applicationContext)

        setContent {
            val state by metricsClient.state.collectAsState()
            var keepScreenOn by remember { mutableStateOf(true) }
            var dimmed by remember { mutableStateOf(false) }

            LaunchedEffect(keepScreenOn) {
                if (keepScreenOn) {
                    window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                } else {
                    window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                }
            }

            LaunchedEffect(dimmed) {
                val lp = window.attributes
                lp.screenBrightness = if (dimmed) 0.10f else WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
                window.attributes = lp
            }

            RustPanelTheme {
                DashboardScreen(
                    state = state,
                    keepScreenOn = keepScreenOn,
                    dimmed = dimmed,
                    onToggleKeepScreenOn = { keepScreenOn = !keepScreenOn },
                    onToggleDim = { dimmed = !dimmed },
                    onMediaAction = { action -> metricsClient.sendMediaAction(action) },
                    onVolumeChange = { level, force -> metricsClient.sendVolume(level, force) },
                    onToggleMute = { metricsClient.toggleMute() }
                )
            }
        }
    }

    override fun onStart() {
        super.onStart()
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
        if (hasFocus) enterImmersiveMode()
    }

    private fun enterImmersiveMode() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        val controller = WindowInsetsControllerCompat(window, window.decorView)
        controller.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller.hide(WindowInsetsCompat.Type.systemBars())
    }
}
