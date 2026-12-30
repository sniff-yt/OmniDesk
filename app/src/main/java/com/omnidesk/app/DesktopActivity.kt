package com.omnidesk.app

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.Crossfade
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.omnidesk.app.desktop.DesktopShell
import com.omnidesk.app.desktop.OsBootScreen
import com.omnidesk.app.ui.theme.OmniDeskTheme

/**
 * Full-screen landscape DeX desktop OS mode with real hardware-init boot screen & lock screen.
 * Works directly on ANY phone or tablet without a cable.
 */
class DesktopActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val insets = WindowCompat.getInsetsController(window, window.decorView)
        insets.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        insets.hide(WindowInsetsCompat.Type.systemBars())

        val app = application as OmniDeskApp
        val skipBoot = intent.getBooleanExtra("skip_boot", false)

        setContent {
            val settings by app.preferences.state.collectAsState()
            var booted by remember { mutableStateOf(skipBoot) }
            OmniDeskTheme(themeMode = settings.themeMode, dynamicColor = settings.dynamicColor) {
                Crossfade(targetState = booted, label = "os_boot_transition") { isDesktop ->
                    if (!isDesktop) {
                        OsBootScreen(
                            app = app,
                            style = settings.style,
                            onBootComplete = { booted = true },
                            onOpenLinuxMode = {
                                startActivity(
                                    Intent(this@DesktopActivity, MainActivity::class.java).apply {
                                        putExtra("open_tab", 1)
                                        putExtra("lab_mode", "native_linux")
                                    },
                                )
                                finish()
                            },
                        )
                    } else {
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
                            onOpenQemuTab = {
                                startActivity(
                                    Intent(this@DesktopActivity, MainActivity::class.java).apply {
                                        putExtra("open_tab", 1)
                                        putExtra("lab_mode", "qemu")
                                    },
                                )
                                finish()
                            },
                            showCursorOverlay = false,
                        )
                    }
                }
            }
        }
    }
}
