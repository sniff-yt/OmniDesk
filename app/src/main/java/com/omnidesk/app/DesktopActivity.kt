package com.omnidesk.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.omnidesk.app.desktop.DesktopShell
import com.omnidesk.app.ui.theme.OmniDeskTheme

/**
 * Full-screen landscape DeX desktop mode that works directly on ANY phone or tablet
 * (Vivo, Oppo, Redmi, Poco, Xiaomi, Samsung, Motorola, Pixel, Realme, etc.) without a cable.
 */
class DesktopActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val insets = WindowCompat.getInsetsController(window, window.decorView)
        insets.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        insets.hide(WindowInsetsCompat.Type.systemBars())

        val app = application as OmniDeskApp
        setContent {
            val settings by app.preferences.state.collectAsState()
            OmniDeskTheme(themeMode = settings.themeMode, dynamicColor = settings.dynamicColor) {
                DesktopShell(
                    controller = app.desktopController,
                    settings = settings,
                    displayId = 0,
                    terminal = app.terminal,
                    shizuku = app.shizukuBridge,
                    processManager = app.processManager,
                    onChangeStyle = { app.preferences.setStyle(it) },
                    onChangeWallpaper = { app.preferences.setWallpaper(it) },
                    onExitDesktop = { finish() },
                    onOpenQemuTab = { finish() },
                    showCursorOverlay = false,
                )
            }
        }
    }
}
