package com.omnidesk.app.desktop

import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Android
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.BatteryStd
import androidx.compose.material.icons.rounded.Calculate
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CropSquare
import androidx.compose.material.icons.rounded.DesktopWindows
import androidx.compose.material.icons.rounded.DeveloperBoard
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.ExitToApp
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Minimize
import androidx.compose.material.icons.rounded.OpenInFull
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.ViewSidebar
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.omnidesk.app.qemu.engine.EmbeddedTerminal
import com.omnidesk.app.qemu.service.VmProcessManager
import com.omnidesk.app.shizuku.ShizukuBridge
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

fun appIcon(appId: DesktopAppId): ImageVector = when (appId) {
    DesktopAppId.FILES -> Icons.Rounded.Folder
    DesktopAppId.TERMINAL -> Icons.Rounded.Terminal
    DesktopAppId.BROWSER -> Icons.Rounded.Language
    DesktopAppId.APP_DRAWER -> Icons.Rounded.Android
    DesktopAppId.SYSTEM_MONITOR -> Icons.Rounded.Memory
    DesktopAppId.NOTES -> Icons.Rounded.EditNote
    DesktopAppId.CALCULATOR -> Icons.Rounded.Calculate
    DesktopAppId.SETTINGS -> Icons.Rounded.Settings
    DesktopAppId.QEMU_CONSOLE -> Icons.Rounded.DeveloperBoard
}

/**
 * Full multi-window desktop shell rendered inside External Displays (Presentation),
 * On-Device Landscape Mode (DesktopActivity), and the Test Lab real VirtualDisplay surface.
 */
@Composable
fun DesktopShell(
    controller: DesktopWindowController,
    settings: DesktopSettingsState,
    displayId: Int,
    terminal: EmbeddedTerminal?,
    shizuku: ShizukuBridge?,
    processManager: VmProcessManager?,
    onChangeStyle: (DesktopStyle) -> Unit,
    onChangeWallpaper: (WallpaperPreset) -> Unit,
    onExitDesktop: (() -> Unit)? = null,
    onOpenQemuTab: () -> Unit = {},
    showCursorOverlay: Boolean = false,
    cursorLabel: String? = null,
) {
    val context = LocalContext.current
    val style = settings.style
    val density = LocalDensity.current
    var clockText by remember { mutableStateOf("") }
    var dateText by remember { mutableStateOf("") }
    var batteryPct by remember { mutableIntStateOf(100) }

    LaunchedEffect(Unit) {
        val timeFmt = SimpleDateFormat("HH:mm", Locale.getDefault())
        val dateFmt = SimpleDateFormat("EEE, MMM d", Locale.getDefault())
        while (true) {
            val now = Date()
            clockText = timeFmt.format(now)
            dateText = dateFmt.format(now)
            val bat = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            if (bat != null) {
                val lvl = bat.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
                val scl = bat.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
                batteryPct = ((lvl * 100f) / scl).roundToInt()
            }
            delay(5000)
        }
    }

    val topInset = when (style) {
        DesktopStyle.UBUNTU_GNOME, DesktopStyle.ELEMENTARY_OS -> 28.dp
        else -> 0.dp
    }
    val bottomInset = when (style) {
        DesktopStyle.ONE_DEX, DesktopStyle.KDE_PLASMA -> 48.dp
        DesktopStyle.PIXEL_DESK, DesktopStyle.ELEMENTARY_OS -> 56.dp
        DesktopStyle.UBUNTU_GNOME -> 0.dp
    }
    val startInset = if (style == DesktopStyle.UBUNTU_GNOME) 54.dp else 0.dp

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(Brush.linearGradient(settings.wallpaper.colors))
            .pointerInput(Unit) {
                detectTapGestures {
                    controller.startMenuOpen = false
                    controller.quickSettingsOpen = false
                }
            },
    ) {
        val workspaceW = (maxWidth - startInset).value.coerceAtLeast(320f)
        val workspaceH = (maxHeight - topInset - bottomInset).value.coerceAtLeast(200f)

        // Subtle wallpaper ambient shapes
        Box(
            modifier = Modifier
                .size(260.dp)
                .offset(x = maxWidth * 0.65f, y = maxHeight * 0.1f)
                .clip(CircleShape)
                .background(style.accentColor.copy(alpha = 0.18f)),
        )
        Box(
            modifier = Modifier
                .size(300.dp)
                .offset(x = (-60).dp, y = maxHeight * 0.55f)
                .clip(CircleShape)
                .background(Color.White.copy(alpha = 0.06f)),
        )

        // Main Workspace (icons + floating windows)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(start = startInset, top = topInset, bottom = bottomInset),
        ) {
            if (settings.showDesktopIcons) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    listOf(
                        DesktopAppId.FILES,
                        DesktopAppId.TERMINAL,
                        DesktopAppId.BROWSER,
                        DesktopAppId.QEMU_CONSOLE,
                        DesktopAppId.APP_DRAWER,
                        DesktopAppId.NOTES,
                    ).forEach { app ->
                        Column(
                            modifier = Modifier
                                .width(64.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { controller.openApp(app) }
                                .padding(vertical = 6.dp, horizontal = 4.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(38.dp)
                                    .clip(RoundedCornerShape(if (style == DesktopStyle.PIXEL_DESK) 14.dp else 10.dp))
                                    .background(app.badgeColor),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(appIcon(app), null, tint = Color.White, modifier = Modifier.size(22.dp))
                            }
                            Spacer(Modifier.height(4.dp))
                            Text(
                                app.shortLabel,
                                color = Color.White,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }

            // Floating windows
            controller.windows.filterNot { it.minimized }.sortedBy { it.zIndex }.forEach { win ->
                val isActive = controller.activeWindowId == win.id
                val winX = when (win.snapMode) {
                    WindowSnapMode.MAXIMIZED, WindowSnapMode.LEFT_HALF -> 0f
                    WindowSnapMode.RIGHT_HALF -> workspaceW / 2f
                    WindowSnapMode.NONE -> win.xDp.coerceIn(0f, (workspaceW - 140f).coerceAtLeast(0f))
                }
                val winY = when (win.snapMode) {
                    WindowSnapMode.NONE -> win.yDp.coerceIn(0f, (workspaceH - 80f).coerceAtLeast(0f))
                    else -> 0f
                }
                val winW = when (win.snapMode) {
                    WindowSnapMode.MAXIMIZED -> workspaceW
                    WindowSnapMode.LEFT_HALF, WindowSnapMode.RIGHT_HALF -> workspaceW / 2f
                    WindowSnapMode.NONE -> win.widthDp.coerceAtMost(workspaceW)
                }
                val winH = when (win.snapMode) {
                    WindowSnapMode.NONE -> win.heightDp.coerceAtMost(workspaceH)
                    else -> workspaceH
                }

                val shape = if (win.snapMode == WindowSnapMode.MAXIMIZED) {
                    RoundedCornerShape(0.dp)
                } else {
                    RoundedCornerShape(if (style == DesktopStyle.PIXEL_DESK) 18.dp else 12.dp)
                }

                Column(
                    modifier = Modifier
                        .offset {
                            with(density) { IntOffset(winX.dp.roundToPx(), winY.dp.roundToPx()) }
                        }
                        .size(winW.dp, winH.dp)
                        .zIndex(win.zIndex.toFloat())
                        .shadow(if (isActive) 16.dp else 6.dp, shape)
                        .clip(shape)
                        .border(
                            width = if (isActive) 1.dp else 0.5.dp,
                            color = if (isActive) style.accentColor.copy(alpha = 0.7f) else Color.White.copy(alpha = 0.14f),
                            shape = shape,
                        )
                        .background(Color(0xFF0F172A))
                        .pointerInput(win.id) {
                            detectTapGestures { controller.focusWindow(win.id) }
                        },
                ) {
                    // Titlebar
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(34.dp)
                            .background(if (isActive) style.windowChromeColor else style.windowChromeColor.copy(alpha = 0.82f))
                            .pointerInput(win.id, workspaceW, workspaceH) {
                                detectDragGestures(
                                    onDragStart = { controller.focusWindow(win.id) },
                                    onDrag = { change, dragAmount ->
                                        change.consume()
                                        with(density) {
                                            controller.moveWindow(
                                                win.id,
                                                dragAmount.x.toDp().value,
                                                dragAmount.y.toDp().value,
                                                workspaceW,
                                                workspaceH,
                                            )
                                        }
                                    },
                                )
                            }
                            .padding(horizontal = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (style == DesktopStyle.ELEMENTARY_OS) {
                            TrafficDot(Color(0xFFFF5F56)) { controller.closeWindow(win.id) }
                            Spacer(Modifier.width(6.dp))
                            TrafficDot(Color(0xFFFFBD2E)) { controller.toggleMinimize(win.id) }
                            Spacer(Modifier.width(6.dp))
                            TrafficDot(Color(0xFF27C93F)) { controller.toggleMaximize(win.id) }
                            Spacer(Modifier.width(10.dp))
                        }

                        Icon(appIcon(win.appId), null, tint = win.appId.badgeColor, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(
                            win.title,
                            color = Color.White,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )

                        // Snap left / right
                        WindowChromeButton(Icons.Rounded.ViewSidebar, "Snap Left") {
                            controller.snapWindow(win.id, WindowSnapMode.LEFT_HALF)
                        }
                        if (style != DesktopStyle.ELEMENTARY_OS) {
                            WindowChromeButton(Icons.Rounded.Minimize, "Minimize") {
                                controller.toggleMinimize(win.id)
                            }
                            WindowChromeButton(
                                if (win.snapMode == WindowSnapMode.MAXIMIZED) Icons.Rounded.CropSquare else Icons.Rounded.OpenInFull,
                                "Maximize",
                            ) {
                                controller.toggleMaximize(win.id)
                            }
                            WindowChromeButton(Icons.Rounded.Close, "Close", tint = Color(0xFFFCA5A5)) {
                                controller.closeWindow(win.id)
                            }
                        }
                    }

                    // Body + bottom-right resize grip
                    Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                        DesktopWindowContent(
                            appId = win.appId,
                            style = style,
                            settings = settings,
                            displayId = displayId,
                            terminal = terminal,
                            shizuku = shizuku,
                            processManager = processManager,
                            onChangeStyle = onChangeStyle,
                            onChangeWallpaper = onChangeWallpaper,
                            onOpenQemuTab = onOpenQemuTab,
                        )
                        if (win.snapMode == WindowSnapMode.NONE) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.BottomEnd)
                                    .size(18.dp)
                                    .pointerInput(win.id) {
                                        detectDragGestures { change, drag ->
                                            change.consume()
                                            with(density) {
                                                controller.resizeWindow(
                                                    win.id,
                                                    drag.x.toDp().value,
                                                    drag.y.toDp().value,
                                                )
                                            }
                                        }
                                    },
                                contentAlignment = Alignment.BottomEnd,
                            ) {
                                Box(
                                    modifier = Modifier
                                        .padding(3.dp)
                                        .size(6.dp)
                                        .clip(CircleShape)
                                        .background(Color.White.copy(alpha = 0.35f)),
                                )
                            }
                        }
                    }
                }
            }

            // Start Menu / App Launcher overlay
            AnimatedVisibility(
                visible = controller.startMenuOpen,
                enter = fadeIn() + scaleIn(initialScale = 0.94f),
                exit = fadeOut() + scaleOut(targetScale = 0.94f),
                modifier = Modifier
                    .align(
                        when (style) {
                            DesktopStyle.UBUNTU_GNOME -> Alignment.TopStart
                            DesktopStyle.PIXEL_DESK, DesktopStyle.ELEMENTARY_OS -> Alignment.BottomCenter
                            else -> Alignment.BottomStart
                        },
                    )
                    .padding(12.dp)
                    .zIndex(999f),
            ) {
                StartMenuOverlay(
                    style = style,
                    onLaunch = { controller.openApp(it) },
                    onMinimizeAll = { controller.minimizeAll() },
                    onExit = onExitDesktop,
                )
            }

            // Quick Settings overlay
            AnimatedVisibility(
                visible = controller.quickSettingsOpen,
                enter = fadeIn() + scaleIn(initialScale = 0.95f),
                exit = fadeOut() + scaleOut(targetScale = 0.95f),
                modifier = Modifier
                    .align(
                        when (style) {
                            DesktopStyle.UBUNTU_GNOME, DesktopStyle.ELEMENTARY_OS -> Alignment.TopEnd
                            else -> Alignment.BottomEnd
                        },
                    )
                    .padding(12.dp)
                    .zIndex(999f),
            ) {
                QuickSettingsOverlay(
                    style = style,
                    displayId = displayId,
                    batteryPct = batteryPct,
                    onChangeStyle = onChangeStyle,
                    onOpenSettings = { controller.openApp(DesktopAppId.SETTINGS) },
                    onExit = onExitDesktop,
                )
            }
        }

        // Top Bar for Ubuntu GNOME / Elementary
        if (style == DesktopStyle.UBUNTU_GNOME || style == DesktopStyle.ELEMENTARY_OS) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(topInset)
                    .background(style.panelColor)
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .clickable {
                            controller.startMenuOpen = !controller.startMenuOpen
                            controller.quickSettingsOpen = false
                        }
                        .padding(horizontal = 8.dp, vertical = 2.dp),
                ) {
                    Text(
                        if (style == DesktopStyle.UBUNTU_GNOME) "Activities" else "Applications",
                        color = style.panelContentColor,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                Text("$dateText  $clockText", color = style.panelContentColor, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .clickable {
                            controller.quickSettingsOpen = !controller.quickSettingsOpen
                            controller.startMenuOpen = false
                        }
                        .padding(horizontal = 8.dp, vertical = 2.dp),
                ) {
                    Icon(Icons.Rounded.Wifi, null, tint = style.panelContentColor, modifier = Modifier.size(13.dp))
                    Icon(Icons.Rounded.BatteryStd, null, tint = style.panelContentColor, modifier = Modifier.size(13.dp))
                    Text("$batteryPct%", color = style.panelContentColor, fontSize = 10.sp)
                }
            }
        }

        // Left Vertical Dock for Ubuntu GNOME
        if (style == DesktopStyle.UBUNTU_GNOME) {
            Column(
                modifier = Modifier
                    .padding(top = topInset)
                    .width(startInset)
                    .fillMaxHeight()
                    .background(Color(0xD6180210))
                    .padding(vertical = 10.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                DesktopAppId.entries.take(7).forEach { app ->
                    val open = controller.windows.any { it.appId == app }
                    val active = controller.windows.firstOrNull { it.id == controller.activeWindowId }?.appId == app
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .width(3.dp)
                                .height(if (active) 20.dp else if (open) 8.dp else 0.dp)
                                .clip(RoundedCornerShape(2.dp))
                                .background(style.accentColor),
                        )
                        Spacer(Modifier.width(4.dp))
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (active) app.badgeColor else app.badgeColor.copy(alpha = 0.78f))
                                .clickable { controller.openApp(app) },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(appIcon(app), app.title, tint = Color.White, modifier = Modifier.size(19.dp))
                        }
                    }
                }
                Spacer(Modifier.weight(1f))
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color.White.copy(alpha = 0.14f))
                        .clickable {
                            controller.startMenuOpen = !controller.startMenuOpen
                            controller.quickSettingsOpen = false
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Rounded.Apps, "All Apps", tint = Color.White, modifier = Modifier.size(20.dp))
                }
            }
        }

        // Bottom Taskbar / Floating Pill Dock for One DeX, KDE Plasma, Pixel Desk, Elementary
        if (style != DesktopStyle.UBUNTU_GNOME) {
            val isFloating = style == DesktopStyle.PIXEL_DESK || style == DesktopStyle.ELEMENTARY_OS
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(bottom = if (isFloating) 8.dp else 0.dp),
                contentAlignment = Alignment.Center,
            ) {
                Surface(
                    shape = if (isFloating) RoundedCornerShape(999.dp) else RoundedCornerShape(0.dp),
                    color = style.panelColor,
                    modifier = if (isFloating) {
                        Modifier.border(1.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(999.dp))
                    } else {
                        Modifier.fillMaxWidth().height(bottomInset)
                    },
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = if (isFloating) 14.dp else 10.dp, vertical = if (isFloating) 6.dp else 0.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        // Start / Launcher trigger
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(style.accentColor.copy(alpha = if (controller.startMenuOpen) 0.9f else 0.28f))
                                .clickable {
                                    controller.startMenuOpen = !controller.startMenuOpen
                                    controller.quickSettingsOpen = false
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                if (style == DesktopStyle.KDE_PLASMA) Icons.Rounded.DesktopWindows else Icons.Rounded.Apps,
                                "Apps",
                                tint = Color.White,
                                modifier = Modifier.size(19.dp),
                            )
                        }

                        if (!isFloating) Spacer(Modifier.width(4.dp))

                        // Pinned + open apps
                        val pinned = listOf(
                            DesktopAppId.FILES,
                            DesktopAppId.TERMINAL,
                            DesktopAppId.BROWSER,
                            DesktopAppId.APP_DRAWER,
                            DesktopAppId.QEMU_CONSOLE,
                            DesktopAppId.SYSTEM_MONITOR,
                            DesktopAppId.NOTES,
                        )
                        pinned.forEach { app ->
                            val win = controller.windows.firstOrNull { it.appId == app }
                            val isActive = win != null && win.id == controller.activeWindowId && !win.minimized
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (isActive) Color.White.copy(alpha = 0.16f) else Color.Transparent)
                                    .clickable {
                                        if (win == null) controller.openApp(app)
                                        else if (isActive) controller.toggleMinimize(win.id)
                                        else controller.focusWindow(win.id)
                                    }
                                    .padding(horizontal = 6.dp, vertical = 4.dp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(28.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(app.badgeColor),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(appIcon(app), app.shortLabel, tint = Color.White, modifier = Modifier.size(16.dp))
                                }
                                if (win != null) {
                                    Spacer(Modifier.height(2.dp))
                                    Box(
                                        modifier = Modifier
                                            .width(if (isActive) 16.dp else 6.dp)
                                            .height(2.dp)
                                            .clip(RoundedCornerShape(2.dp))
                                            .background(style.accentColor),
                                    )
                                }
                            }
                        }

                        if (!isFloating) {
                            Spacer(Modifier.weight(1f))
                            // System Tray Pill (Samsung DeX / KDE style)
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = Color.White.copy(alpha = 0.1f),
                                modifier = Modifier.clickable {
                                    controller.quickSettingsOpen = !controller.quickSettingsOpen
                                    controller.startMenuOpen = false
                                },
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Text("D#$displayId", color = style.accentColor, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                    Icon(Icons.Rounded.Wifi, null, tint = style.panelContentColor, modifier = Modifier.size(13.dp))
                                    Icon(Icons.Rounded.BatteryStd, null, tint = style.panelContentColor, modifier = Modifier.size(13.dp))
                                    Text("$batteryPct%", color = style.panelContentColor, fontSize = 10.sp)
                                    Text(clockText, color = style.panelContentColor, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }
                    }
                }
            }
        }

        // Virtual Pointer Cursor Overlay (when trackpad mode is enabled)
        if (showCursorOverlay) {
            Box(
                modifier = Modifier
                    .offset { IntOffset(controller.pointerX.roundToInt(), controller.pointerY.roundToInt()) }
                    .zIndex(2000f),
            ) {
                Box(
                    modifier = Modifier
                        .size(14.dp)
                        .clip(CircleShape)
                        .background(Color.White)
                        .border(2.dp, Color.Black, CircleShape),
                )
            }
        }

        // Optional compact telemetry badge
        if (cursorLabel != null && settings.showFpsOverlay) {
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = Color.Black.copy(alpha = 0.55f),
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = topInset + 8.dp, end = 8.dp)
                    .zIndex(1500f),
            ) {
                Text(
                    cursorLabel,
                    color = Color(0xFF6EE7B7),
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                )
            }
        }
    }
}

@Composable
private fun StartMenuOverlay(
    style: DesktopStyle,
    onLaunch: (DesktopAppId) -> Unit,
    onMinimizeAll: () -> Unit,
    onExit: (() -> Unit)?,
) {
    var query by remember { mutableStateOf("") }
    val filtered = remember(query) {
        if (query.isBlank()) DesktopAppId.entries
        else DesktopAppId.entries.filter { it.title.contains(query, ignoreCase = true) }
    }

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = Color(0xF0111827),
        modifier = Modifier
            .width(340.dp)
            .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(20.dp)),
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(999.dp))
                    .background(Color(0xFF1F2937))
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Rounded.Search, null, tint = Color(0xFF94A3B8), modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(8.dp))
                BasicTextField(
                    value = query,
                    onValueChange = { query = it },
                    singleLine = true,
                    textStyle = TextStyle(color = Color.White, fontSize = 12.sp),
                    cursorBrush = SolidColor(style.accentColor),
                    modifier = Modifier.weight(1f),
                )
            }

            filtered.chunked(3).forEach { rowApps ->
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    rowApps.forEach { app ->
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(12.dp))
                                .background(Color(0xFF1E293B).copy(alpha = 0.7f))
                                .clickable { onLaunch(app) }
                                .padding(10.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Box(
                                modifier = Modifier.size(34.dp).clip(RoundedCornerShape(10.dp)).background(app.badgeColor),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(appIcon(app), null, tint = Color.White, modifier = Modifier.size(18.dp))
                            }
                            Spacer(Modifier.height(4.dp))
                            Text(app.shortLabel, color = Color.White, fontSize = 10.sp, maxLines = 1, textAlign = TextAlign.Center)
                        }
                    }
                    repeat(3 - rowApps.size) { Spacer(Modifier.weight(1f)) }
                }
            }

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(
                    "Show Desktop",
                    color = Color(0xFF93C5FD),
                    fontSize = 11.sp,
                    modifier = Modifier.clickable(onClick = onMinimizeAll).padding(4.dp),
                )
                if (onExit != null) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.clickable(onClick = onExit).padding(4.dp),
                    ) {
                        Icon(Icons.Rounded.ExitToApp, null, tint = Color(0xFFFCA5A5), modifier = Modifier.size(14.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Exit", color = Color(0xFFFCA5A5), fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}

@Composable
private fun QuickSettingsOverlay(
    style: DesktopStyle,
    displayId: Int,
    batteryPct: Int,
    onChangeStyle: (DesktopStyle) -> Unit,
    onOpenSettings: () -> Unit,
    onExit: (() -> Unit)?,
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = Color(0xF0111827),
        modifier = Modifier
            .width(260.dp)
            .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(18.dp)),
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("OmniDesk · Display #$displayId", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                Text("$batteryPct%", color = Color(0xFF6EE7B7), fontSize = 11.sp)
            }
            Text("Switch Distro Style", color = Color(0xFF94A3B8), fontSize = 10.sp)
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                DesktopStyle.entries.forEach { s ->
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = if (s == style) s.accentColor.copy(alpha = 0.35f) else Color(0xFF1E293B),
                        modifier = Modifier.fillMaxWidth().clickable { onChangeStyle(s) },
                    ) {
                        Text(s.label, color = Color.White, fontSize = 11.sp, modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp))
                    }
                }
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Settings", color = style.accentColor, fontSize = 11.sp, modifier = Modifier.clickable(onClick = onOpenSettings).padding(4.dp))
                if (onExit != null) {
                    Text("Exit Desktop", color = Color(0xFFFCA5A5), fontSize = 11.sp, modifier = Modifier.clickable(onClick = onExit).padding(4.dp))
                }
            }
        }
    }
}

@Composable
private fun WindowChromeButton(
    icon: ImageVector,
    contentDescription: String,
    tint: Color = Color(0xFFCBD5E1),
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .size(24.dp)
            .clip(CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription, tint = tint, modifier = Modifier.size(14.dp))
    }
}

@Composable
private fun TrafficDot(color: Color, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(11.dp)
            .clip(CircleShape)
            .background(color)
            .clickable(onClick = onClick),
    )
}
