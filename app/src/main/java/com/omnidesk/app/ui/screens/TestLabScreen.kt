package com.omnidesk.app.ui.screens

import android.net.Uri
import android.view.MotionEvent
import android.view.TextureView
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DesktopWindows
import androidx.compose.material.icons.rounded.DeveloperBoard
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.Keyboard
import androidx.compose.material.icons.rounded.Mouse
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material3.Button
import androidx.compose.material3.ContainedLoadingIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.omnidesk.app.OmniDeskApp
import com.omnidesk.app.desktop.DesktopStyle
import com.omnidesk.app.qemu.data.LogLevel
import com.omnidesk.app.qemu.data.VmConfig
import com.omnidesk.app.qemu.data.VmExecutionMode
import com.omnidesk.app.qemu.data.VmStatus
import com.omnidesk.app.qemu.engine.DownloadState
import com.omnidesk.app.qemu.vnc.VncState
import com.omnidesk.app.qemu.vnc.X11Keysyms
import com.omnidesk.app.ui.components.ExpressiveGroupColumn
import com.omnidesk.app.ui.components.ExpressiveGroupRow
import com.omnidesk.app.ui.components.InfoTag
import com.omnidesk.app.ui.components.SectionCard
import com.omnidesk.app.ui.components.StatusPill
import java.io.File
import kotlin.math.roundToInt

private enum class LabMode(val label: String) {
    NATIVE_LINUX("Native Linux"),
    ISOBOX_QEMU("QEMU Full OS"),
    VIRTUAL_DISPLAY("VirtualDisplay"),
    REMOTE_VNC("Remote VNC"),
}

private data class ResPreset(val label: String, val w: Int, val h: Int)

private val RESOLUTION_PRESETS = listOf(
    ResPreset("720p", 1280, 720),
    ResPreset("1080p", 1920, 1080),
    ResPreset("1440p", 2560, 1440),
    ResPreset("16:10", 1920, 1200),
    ResPreset("Ultrawide", 2560, 1080),
    ResPreset("4:3", 1024, 768),
)

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun TestLabScreen(
    app: OmniDeskApp,
    requestedMode: String = "native_linux",
    onOpenCatalog: () -> Unit,
) {
    var mode by remember(requestedMode) {
        mutableStateOf(
            when (requestedMode) {
                "qemu" -> LabMode.ISOBOX_QEMU
                "virtual_display" -> LabMode.VIRTUAL_DISPLAY
                "vnc" -> LabMode.REMOTE_VNC
                else -> LabMode.NATIVE_LINUX
            },
        )
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Full OS & Test Lab", style = MaterialTheme.typography.headlineSmall)
                Text(
                    "Boot a real ARM64 Linux desktop (XFCE4/Openbox/LXQt/MATE) or real QEMU x86 OS (TinyCore/CorePlus/Debian) with live boot logs.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    LabMode.entries.forEach { tab ->
                        FilterChip(
                            selected = mode == tab,
                            onClick = { mode = tab },
                            label = { Text(tab.label) },
                            leadingIcon = {
                                Icon(
                                    imageVector = when (tab) {
                                        LabMode.NATIVE_LINUX -> Icons.Rounded.DeveloperBoard
                                        LabMode.ISOBOX_QEMU -> Icons.Rounded.PlayArrow
                                        LabMode.VIRTUAL_DISPLAY -> Icons.Rounded.DesktopWindows
                                        LabMode.REMOTE_VNC -> Icons.Rounded.Tv
                                    },
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                )
                            },
                        )
                    }
                }
            }
        }

        when (mode) {
            LabMode.NATIVE_LINUX -> item { NativeLinuxPanel(app = app) }
            LabMode.ISOBOX_QEMU -> item { IsoBoxQemuPanel(app = app, onOpenCatalog = onOpenCatalog) }
            LabMode.VIRTUAL_DISPLAY -> item { VirtualDisplayLabPanel(app = app) }
            LabMode.REMOTE_VNC -> item { RemoteVncPanel(app = app) }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun NativeLinuxPanel(app: OmniDeskApp) {
    val context = LocalContext.current
    val st by app.nativeLinux.status.collectAsState()
    val logs by app.nativeLinux.logs.collectAsState()
    val vncState by app.nativeLinux.vncClient.state.collectAsState()
    val frameVersion by app.nativeLinux.vncClient.frameVersion.collectAsState()
    var includeFirefox by remember { mutableStateOf(false) }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // Live native Linux desktop framebuffer + Fullscreen launcher
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(24.dp),
            color = Color.Black,
        ) {
            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    StatusPill(
                        label = when {
                            vncState is VncState.Connected -> "LIVE · ${(vncState as VncState.Connected).width}×${(vncState as VncState.Connected).height}"
                            st.state == com.omnidesk.app.linux.NativeLinuxState.INSTALLING -> "INSTALLING…"
                            st.state == com.omnidesk.app.linux.NativeLinuxState.BOOTING -> "BOOTING…"
                            else -> st.selectedEnv.label
                        },
                        containerColor = if (vncState is VncState.Connected) Color(0xFF14532D) else Color(0xFF1E293B),
                        contentColor = if (vncState is VncState.Connected) Color(0xFF86EFAC) else Color.White,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        IconButton(
                            onClick = {
                                context.startActivity(
                                    android.content.Intent(context, com.omnidesk.app.FullOsActivity::class.java).apply {
                                        putExtra("source", "linux")
                                    },
                                )
                            },
                            modifier = Modifier.size(32.dp),
                        ) {
                            Icon(Icons.Rounded.Fullscreen, "Fullscreen OS", tint = Color.White, modifier = Modifier.size(20.dp))
                        }
                        if (st.state == com.omnidesk.app.linux.NativeLinuxState.RUNNING ||
                            st.state == com.omnidesk.app.linux.NativeLinuxState.BOOTING ||
                            st.state == com.omnidesk.app.linux.NativeLinuxState.INSTALLING
                        ) {
                            IconButton(onClick = { app.nativeLinux.stopDesktop() }, modifier = Modifier.size(32.dp)) {
                                Icon(Icons.Rounded.Stop, "Stop", tint = Color(0xFFF87171), modifier = Modifier.size(20.dp))
                            }
                        }
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(16f / 9f)
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color(0xFF05070B)),
                    contentAlignment = Alignment.Center,
                ) {
                    when {
                        vncState is VncState.Connected -> {
                            Canvas(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .pointerInput(Unit) {
                                        detectTapGestures { tap ->
                                            val fbW = app.nativeLinux.vncClient.currentWidth.toFloat().coerceAtLeast(1f)
                                            val fbH = app.nativeLinux.vncClient.currentHeight.toFloat().coerceAtLeast(1f)
                                            val fit = minOf(size.width / fbW, size.height / fbH)
                                            val gx = ((tap.x - (size.width - fbW * fit) / 2f) / fit).coerceIn(0f, fbW - 1f)
                                            val gy = ((tap.y - (size.height - fbH * fit) / 2f) / fit).coerceIn(0f, fbH - 1f)
                                            app.nativeLinux.vncClient.sendClick(gx.roundToInt(), gy.roundToInt(), 1)
                                        }
                                    },
                            ) {
                                if (frameVersion >= 0L) {
                                    app.nativeLinux.vncClient.withBitmap { bmp ->
                                        val fbW = bmp.width.toFloat().coerceAtLeast(1f)
                                        val fbH = bmp.height.toFloat().coerceAtLeast(1f)
                                        val fit = minOf(size.width / fbW, size.height / fbH)
                                        val dw = fbW * fit
                                        val dh = fbH * fit
                                        drawImage(
                                            image = bmp.asImageBitmap(),
                                            dstOffset = IntOffset(((size.width - dw) / 2f).roundToInt(), ((size.height - dh) / 2f).roundToInt()),
                                            dstSize = IntSize(dw.roundToInt(), dh.roundToInt()),
                                        )
                                    }
                                }
                            }
                        }
                        st.state == com.omnidesk.app.linux.NativeLinuxState.INSTALLING ||
                            st.state == com.omnidesk.app.linux.NativeLinuxState.BOOTING -> {
                            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                ContainedLoadingIndicator(modifier = Modifier.size(48.dp))
                                Text(st.message, color = Color.White, fontSize = 12.sp)
                            }
                        }
                        else -> {
                            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Icon(Icons.Rounded.DeveloperBoard, null, tint = Color(0xFF4ADE80), modifier = Modifier.size(34.dp))
                                Text("Real Native ARM64 Linux Desktop", color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                                Text(
                                    "Runs directly inside bundled Alpine 3.21.3 + PRoot + Xtigervnc at native phone speed — zero x86 slowdown. Also streams straight to Google TV / Samsung TV (/tv)!",
                                    color = Color(0xFF94A3B8),
                                    fontSize = 11.sp,
                                )
                            }
                        }
                    }
                }
            }
        }

        // Desktop Environment Picker (Install & Boot)
        SectionCard(
            title = "Linux Desktop Environments (Alpine 3.21 ARM64)",
            subtitle = "Real X11 sessions — choose lightweight Openbox or full XFCE4 / LXQt / MATE",
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    listOf("720p" to (1280 to 720), "900p" to (1600 to 900), "1080p" to (1920 to 1080)).forEach { (lbl, pair) ->
                        FilterChip(
                            selected = st.width == pair.first && st.height == pair.second,
                            onClick = { app.nativeLinux.setResolution(pair.first, pair.second) },
                            label = { Text("$lbl (${pair.first}×${pair.second})") },
                        )
                    }
                    FilterChip(
                        selected = includeFirefox,
                        onClick = { includeFirefox = !includeFirefox },
                        label = { Text("+ Firefox Browser") },
                    )
                }

                ExpressiveGroupColumn {
                    com.omnidesk.app.linux.LinuxDesktopEnv.entries.forEachIndexed { idx, env ->
                        val installed = st.installedEnvs.contains(env) && st.vncServerInstalled
                        val isBusy = st.state == com.omnidesk.app.linux.NativeLinuxState.INSTALLING ||
                            st.state == com.omnidesk.app.linux.NativeLinuxState.BOOTING
                        ExpressiveGroupRow(
                            index = idx,
                            count = com.omnidesk.app.linux.LinuxDesktopEnv.entries.size,
                            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Text(env.label, style = MaterialTheme.typography.titleSmall)
                                        if (installed) {
                                            StatusPill("INSTALLED", Color(0xFFDCFCE7), Color(0xFF166534))
                                        }
                                    }
                                    Text(
                                        "${env.subtitle} · ${env.approxSizeLabel}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                Spacer(Modifier.width(8.dp))
                                if (installed) {
                                    Button(
                                        enabled = !isBusy,
                                        onClick = {
                                            app.nativeLinux.bootDesktop(env)
                                            context.startActivity(
                                                android.content.Intent(context, com.omnidesk.app.FullOsActivity::class.java).apply {
                                                    putExtra("source", "linux")
                                                },
                                            )
                                        },
                                    ) {
                                        Icon(Icons.Rounded.PlayArrow, null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Boot")
                                    }
                                } else {
                                    FilledTonalButton(
                                        enabled = !isBusy,
                                        onClick = { app.nativeLinux.installDesktop(env, includeFirefox = includeFirefox) },
                                    ) {
                                        Icon(Icons.Rounded.Download, null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Install")
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        if (logs.isNotEmpty()) {
            SectionCard(
                title = "Live Linux Boot & Install Log",
                trailing = {
                    Text(
                        "Clear",
                        color = MaterialTheme.colorScheme.primary,
                        style = MaterialTheme.typography.labelMedium,
                        modifier = Modifier.clickable { app.nativeLinux.clearLogs() },
                    )
                },
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    logs.takeLast(16).forEach { line ->
                        Text(
                            line,
                            fontSize = 10.sp,
                            fontFamily = FontFamily.Monospace,
                            color = if (line.contains("ERROR", ignoreCase = true)) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun VirtualDisplayLabPanel(app: OmniDeskApp) {
    val settings by app.preferences.state.collectAsState()
    val vdStatus by app.virtualDisplayLab.status.collectAsState()
    var trackpadMode by remember { mutableStateOf(false) }
    var dpiSlider by remember(settings.testDpi) { mutableFloatStateOf(settings.testDpi.toFloat()) }

    DisposableEffect(Unit) {
        onDispose { app.virtualDisplayLab.stop() }
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // Real Monitor Frame hosting the actual Android VirtualDisplay TextureView
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(24.dp),
            color = Color(0xFF0A0D14),
        ) {
            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        StatusPill(
                            label = if (vdStatus.active) "LIVE · D#${vdStatus.displayId}" else "INIT",
                            containerColor = if (vdStatus.active) Color(0xFF14532D) else Color(0xFF334155),
                            contentColor = if (vdStatus.active) Color(0xFF86EFAC) else Color.White,
                        )
                        Text(
                            "${vdStatus.width}×${vdStatus.height} @ ${vdStatus.dpi}dpi · ${vdStatus.fps} FPS",
                            color = Color(0xFFE2E8F0),
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace,
                        )
                    }
                    FilledTonalButton(
                        onClick = { trackpadMode = !trackpadMode },
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                        modifier = Modifier.height(30.dp),
                    ) {
                        Icon(
                            if (trackpadMode) Icons.Rounded.Mouse else Icons.Rounded.TouchApp,
                            null,
                            modifier = Modifier.size(14.dp),
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(if (trackpadMode) "Trackpad" else "Touch", fontSize = 11.sp)
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio((settings.testWidth.toFloat() / settings.testHeight.toFloat()).coerceIn(1.2f, 2.4f))
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color.Black)
                        .pointerInput(trackpadMode, vdStatus.width, vdStatus.height) {
                            if (!trackpadMode) {
                                detectTapGestures { offset ->
                                    val nx = offset.x / size.width.toFloat().coerceAtLeast(1f)
                                    val ny = offset.y / size.height.toFloat().coerceAtLeast(1f)
                                    app.virtualDisplayLab.dispatchTouchNormalized(nx, ny, MotionEvent.ACTION_DOWN)
                                    app.virtualDisplayLab.dispatchTouchNormalized(nx, ny, MotionEvent.ACTION_UP)
                                }
                            }
                        }
                        .pointerInput(trackpadMode, settings.cursorSpeed) {
                            if (trackpadMode) {
                                detectDragGestures { change, drag ->
                                    change.consume()
                                    app.virtualDisplayLab.moveCursorBy(
                                        drag.x * settings.cursorSpeed * 1.4f,
                                        drag.y * settings.cursorSpeed * 1.4f,
                                    )
                                }
                            } else {
                                detectDragGestures(
                                    onDragStart = { start ->
                                        val nx = start.x / size.width.toFloat().coerceAtLeast(1f)
                                        val ny = start.y / size.height.toFloat().coerceAtLeast(1f)
                                        app.virtualDisplayLab.dispatchTouchNormalized(nx, ny, MotionEvent.ACTION_DOWN)
                                    },
                                    onDragEnd = {
                                        val nx = app.desktopController.pointerX / vdStatus.width.toFloat().coerceAtLeast(1f)
                                        val ny = app.desktopController.pointerY / vdStatus.height.toFloat().coerceAtLeast(1f)
                                        app.virtualDisplayLab.dispatchTouchNormalized(nx, ny, MotionEvent.ACTION_UP)
                                    },
                                    onDrag = { change, _ ->
                                        change.consume()
                                        val nx = change.position.x / size.width.toFloat().coerceAtLeast(1f)
                                        val ny = change.position.y / size.height.toFloat().coerceAtLeast(1f)
                                        app.virtualDisplayLab.dispatchTouchNormalized(nx, ny, MotionEvent.ACTION_MOVE)
                                    },
                                )
                            }
                        },
                ) {
                    AndroidView(
                        modifier = Modifier.fillMaxSize(),
                        factory = { ctx ->
                            TextureView(ctx).also { tv ->
                                app.virtualDisplayLab.attachTextureView(
                                    textureView = tv,
                                    width = settings.testWidth,
                                    height = settings.testHeight,
                                    dpi = settings.testDpi,
                                )
                            }
                        },
                    )
                    if (vdStatus.errorMessage != null) {
                        Box(modifier = Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.8f)), contentAlignment = Alignment.Center) {
                            Text("VirtualDisplay error: ${vdStatus.errorMessage}", color = Color(0xFFFCA5A5), fontSize = 12.sp)
                        }
                    }
                }

                // Trackpad click strip when trackpad mode active
                if (trackpadMode) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = { app.virtualDisplayLab.clickAtCursor() },
                            modifier = Modifier.weight(1f),
                        ) { Text("Left Click at Cursor") }
                        FilledTonalButton(
                            onClick = { app.virtualDisplayLab.reconfigure(settings.testWidth, settings.testHeight, settings.testDpi) },
                        ) { Icon(Icons.Rounded.Refresh, "Reset") }
                    }
                }
            }
        }

        // Resolution & DPI controls
        SectionCard(title = "Monitor Output Controls", subtitle = "Hot-rebuilds the live Android VirtualDisplay surface") {
            Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                RESOLUTION_PRESETS.forEach { preset ->
                    val selected = settings.testWidth == preset.w && settings.testHeight == preset.h
                    FilterChip(
                        selected = selected,
                        onClick = {
                            app.preferences.setTestResolution(preset.w, preset.h, settings.testDpi)
                            app.virtualDisplayLab.reconfigure(preset.w, preset.h, settings.testDpi)
                        },
                        label = { Text("${preset.label} (${preset.w}×${preset.h})") },
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("Display Density (DPI)", style = MaterialTheme.typography.labelLarge)
                Text("${dpiSlider.roundToInt()} dpi", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            }
            Slider(
                value = dpiSlider,
                onValueChange = { dpiSlider = it },
                onValueChangeFinished = {
                    val dpi = dpiSlider.roundToInt()
                    app.preferences.setTestResolution(settings.testWidth, settings.testHeight, dpi)
                    app.virtualDisplayLab.reconfigure(settings.testWidth, settings.testHeight, dpi)
                },
                valueRange = 120f..320f,
            )
            Spacer(Modifier.height(6.dp))
            Text("Live Distro Style", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(6.dp))
            Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                DesktopStyle.entries.forEach { s ->
                    FilterChip(
                        selected = settings.style == s,
                        onClick = { app.preferences.setStyle(s) },
                        label = { Text(s.label) },
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun IsoBoxQemuPanel(
    app: OmniDeskApp,
    onOpenCatalog: () -> Unit,
) {
    val context = LocalContext.current
    val vms by app.vmRepository.vms.collectAsState()
    val vmStatus by app.processManager.vmStatus.collectAsState()
    val activeVm by app.processManager.activeVm.collectAsState()
    val vncState by app.processManager.vncClient.state.collectAsState()
    val frameVersion by app.processManager.vncClient.frameVersion.collectAsState()
    val logs by app.processManager.logs.collectAsState()
    val downloads by app.isoDownloader.states.collectAsState()
    var keyInput by remember { mutableStateOf("") }

    val isoPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION,
                )
            }
            val vm = vms.firstOrNull()
            if (vm != null) {
                val docName = androidx.documentfile.provider.DocumentFile.fromSingleUri(context, uri)?.name
                    ?: uri.lastPathSegment?.substringAfterLast('/')
                    ?: "custom.iso"
                val safeName = docName.replace(Regex("[^a-zA-Z0-9._-]+"), "_")
                val dest = File(app.alpineManager.isosDir, safeName).apply { parentFile?.mkdirs() }
                val copied = runCatching {
                    context.contentResolver.openInputStream(uri)?.use { input ->
                        dest.outputStream().use { out -> input.copyTo(out, bufferSize = 256 * 1024) }
                    } ?: error("Cannot open selected file")
                    dest.exists() && dest.length() > 0L
                }
                if (copied.isSuccess) {
                    app.vmRepository.upsertVm(
                        vm.copy(
                            isoUri = uri.toString(),
                            isoPathOverride = dest.absolutePath,
                            isoDisplayName = safeName,
                        ),
                    )
                    Toast.makeText(context, "Imported $safeName into ${vm.name}", Toast.LENGTH_SHORT).show()
                } else {
                    app.vmRepository.upsertVm(
                        vm.copy(
                            isoUri = uri.toString(),
                            isoDisplayName = safeName,
                        ),
                    )
                    Toast.makeText(
                        context,
                        "Saved link to $safeName (will import on boot: ${copied.exceptionOrNull()?.message ?: "copy failed"})",
                        Toast.LENGTH_LONG,
                    ).show()
                }
            }
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // Real QEMU Framebuffer Screen
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(24.dp),
            color = Color.Black,
        ) {
            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                    StatusPill(
                        label = when (vncState) {
                            is VncState.Connected -> "QEMU LIVE · ${(vncState as VncState.Connected).width}×${(vncState as VncState.Connected).height}"
                            is VncState.Connecting -> "BOOTING…"
                            else -> vmStatus.name
                        },
                        containerColor = if (vncState is VncState.Connected) Color(0xFF14532D) else Color(0xFF1E293B),
                        contentColor = if (vncState is VncState.Connected) Color(0xFF86EFAC) else Color.White,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        IconButton(
                            onClick = {
                                context.startActivity(
                                    android.content.Intent(context, com.omnidesk.app.FullOsActivity::class.java).apply {
                                        putExtra("source", "qemu")
                                    },
                                )
                            },
                            modifier = Modifier.size(30.dp),
                        ) {
                            Icon(Icons.Rounded.Fullscreen, "Fullscreen OS", tint = Color.White, modifier = Modifier.size(18.dp))
                        }
                        IconButton(onClick = { app.processManager.vncClient.sendKeyCombo(X11Keysyms.CONTROL_L, X11Keysyms.ALT_L, X11Keysyms.DELETE) }, modifier = Modifier.size(30.dp)) {
                            Icon(Icons.Rounded.RestartAlt, "Ctrl+Alt+Del", tint = Color.White, modifier = Modifier.size(18.dp))
                        }
                        if (vmStatus == VmStatus.RUNNING || vmStatus == VmStatus.STARTING) {
                            IconButton(onClick = { app.processManager.stopVm() }, modifier = Modifier.size(30.dp)) {
                                Icon(Icons.Rounded.Stop, "Stop VM", tint = Color(0xFFF87171), modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(16f / 10f)
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color(0xFF05070B)),
                    contentAlignment = Alignment.Center,
                ) {
                    when (vncState) {
                        is VncState.Connected -> {
                            Canvas(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .pointerInput(Unit) {
                                        detectTapGestures { tap ->
                                            val fbW = app.processManager.vncClient.currentWidth.toFloat().coerceAtLeast(1f)
                                            val fbH = app.processManager.vncClient.currentHeight.toFloat().coerceAtLeast(1f)
                                            val fit = minOf(size.width / fbW, size.height / fbH)
                                            val left = (size.width - fbW * fit) / 2f
                                            val top = (size.height - fbH * fit) / 2f
                                            val gx = ((tap.x - left) / fit).coerceIn(0f, fbW - 1f)
                                            val gy = ((tap.y - top) / fit).coerceIn(0f, fbH - 1f)
                                            app.processManager.vncClient.sendClick(gx.roundToInt(), gy.roundToInt(), 1)
                                        }
                                    },
                            ) {
                                if (frameVersion >= 0L) {
                                    app.processManager.vncClient.withBitmap { bmp ->
                                        val fbW = bmp.width.toFloat().coerceAtLeast(1f)
                                        val fbH = bmp.height.toFloat().coerceAtLeast(1f)
                                        val fit = minOf(size.width / fbW, size.height / fbH)
                                        val dw = fbW * fit
                                        val dh = fbH * fit
                                        drawImage(
                                            image = bmp.asImageBitmap(),
                                            dstOffset = IntOffset(((size.width - dw) / 2f).roundToInt(), ((size.height - dh) / 2f).roundToInt()),
                                            dstSize = IntSize(dw.roundToInt(), dh.roundToInt()),
                                        )
                                    }
                                }
                            }
                        }
                        is VncState.Connecting -> {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                ContainedLoadingIndicator(modifier = Modifier.size(52.dp))
                                Spacer(Modifier.height(10.dp))
                                Text("Attaching QEMU display pipe…", color = Color.White, fontSize = 12.sp)
                            }
                        }
                        else -> {
                            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Icon(Icons.Rounded.DeveloperBoard, null, tint = Color(0xFF94A3B8), modifier = Modifier.size(34.dp))
                                Text("Bundled IsoBox QEMU 9.1.2 Ready", color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                                Text(
                                    "Boot Alpine Linux (66 MB), Debian, Android-x86, or your own ISO right here over a private Unix RFB socket.",
                                    color = Color(0xFF94A3B8),
                                    fontSize = 11.sp,
                                )
                            }
                        }
                    }
                }

                // Quick keyboard sender
                if (vncState is VncState.Connected) {
                    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        OutlinedTextField(
                            value = keyInput,
                            onValueChange = { keyInput = it },
                            placeholder = { Text("Send text to QEMU…", fontSize = 12.sp) },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                        )
                        FilledTonalButton(onClick = {
                            app.processManager.vncClient.sendText(keyInput)
                            app.processManager.vncClient.sendKeyTap(X11Keysyms.RETURN)
                            keyInput = ""
                        }) { Text("Send") }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                        listOf("Esc" to X11Keysyms.ESCAPE, "Tab" to X11Keysyms.TAB, "Enter" to X11Keysyms.RETURN, "F2" to X11Keysyms.F2, "F12" to X11Keysyms.F12).forEach { (lbl, ks) ->
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = Color(0xFF1E293B),
                                modifier = Modifier.clickable { app.processManager.vncClient.sendKeyTap(ks) },
                            ) {
                                Text(lbl, color = Color.White, fontSize = 11.sp, modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp))
                            }
                        }
                    }
                }
            }
        }

        // VM Presets powered by IsoBox engine
        SectionCard(
            title = "IsoBox QEMU Profiles",
            subtitle = "Runs inside bundled PRoot + Alpine 3.21.3 (arm64-v8a)",
            trailing = {
                FilledTonalButton(onClick = { isoPicker.launch(arrayOf("*/*")) }, contentPadding = PaddingValues(horizontal = 10.dp)) {
                    Icon(Icons.Rounded.FolderOpen, null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Pick ISO", fontSize = 12.sp)
                }
            },
        ) {
            ExpressiveGroupColumn {
                vms.forEachIndexed { idx, vm ->
                    val isoFile = File(app.alpineManager.isosDir, vm.isoDisplayName)
                    val isoReady = isoFile.exists() && isoFile.length() > 0L
                    val dlState = downloads[vm.isoDisplayName]
                    val runningThis = activeVm?.id == vm.id && (vmStatus == VmStatus.RUNNING || vmStatus == VmStatus.STARTING)

                    ExpressiveGroupRow(index = idx, count = vms.size, containerColor = MaterialTheme.colorScheme.surfaceContainerHigh) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(vm.name, style = MaterialTheme.typography.titleSmall)
                                    Text(
                                        "${vm.ramMb} MB RAM · ${vm.cpuCores} vCPU · ${if (isoReady) "ISO ready" else vm.isoDisplayName}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                if (runningThis) {
                                    FilledTonalButton(onClick = { app.processManager.stopVm() }) {
                                        Icon(Icons.Rounded.Stop, null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Stop")
                                    }
                                } else if (isoReady || vm.isoUri.startsWith("content://") || vm.isoPathOverride.startsWith("content://")) {
                                    Button(onClick = { app.processManager.startVm(vm) }) {
                                        Icon(Icons.Rounded.PlayArrow, null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Boot")
                                    }
                                } else if (vm.cloudIsoUrl.isNotBlank()) {
                                    FilledTonalButton(onClick = {
                                        app.isoDownloader.startDownload(
                                            id = vm.id,
                                            url = vm.cloudIsoUrl,
                                            fileName = vm.isoDisplayName,
                                        )
                                    }) {
                                        Icon(Icons.Rounded.Download, null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Get ISO")
                                    }
                                } else {
                                    FilledTonalButton(onClick = onOpenCatalog) { Text("Catalog") }
                                }
                            }
                            val dl = downloads[vm.id] ?: dlState
                            if (dl is DownloadState.Downloading) {
                                LinearWavyProgressIndicator(
                                    progress = { dl.progress ?: 0.25f },
                                    modifier = Modifier.fillMaxWidth(),
                                )
                                val mb = dl.downloadedBytes / (1024f * 1024f)
                                val total = if (dl.totalBytes > 0L) "%.1f MB".format(dl.totalBytes / (1024f * 1024f)) else "?"
                                Text("%.1f / %s (%d stream)".format(mb, total, dl.streams), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                            }
                        }
                    }
                }
            }
        }

        // Live QEMU Logs
        if (logs.isNotEmpty()) {
            SectionCard(
                title = "Engine Log",
                trailing = {
                    Text(
                        "Clear",
                        color = MaterialTheme.colorScheme.primary,
                        style = MaterialTheme.typography.labelMedium,
                        modifier = Modifier.clickable { app.processManager.clearLogs() },
                    )
                },
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    logs.takeLast(12).forEach { entry ->
                        Text(
                            "[${entry.tag}] ${entry.message}",
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace,
                            color = when (entry.level) {
                                LogLevel.ERROR -> MaterialTheme.colorScheme.error
                                LogLevel.WARN -> MaterialTheme.colorScheme.primary
                                else -> MaterialTheme.colorScheme.onSurfaceVariant
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun RemoteVncPanel(app: OmniDeskApp) {
    var host by remember { mutableStateOf("127.0.0.1") }
    var port by remember { mutableStateOf("5900") }
    var password by remember { mutableStateOf("") }
    val vncState by app.processManager.vncClient.state.collectAsState()
    val frameVersion by app.processManager.vncClient.frameVersion.collectAsState()

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SectionCard(
            title = "Attach to External QEMU / IsoBox / Termux VNC",
            subtitle = "Connect live over RFB/TCP to a running QEMU desktop on this phone or your PC.",
        ) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = host, onValueChange = { host = it }, label = { Text("Host") }, singleLine = true, modifier = Modifier.weight(1.4f))
                OutlinedTextField(value = port, onValueChange = { port = it }, label = { Text("Port") }, singleLine = true, modifier = Modifier.weight(0.7f))
            }
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(value = password, onValueChange = { password = it }, label = { Text("VNC Password (optional)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = {
                        val p = port.toIntOrNull() ?: 5900
                        val vm = VmConfig(
                            name = "Remote $host:$p",
                            executionMode = VmExecutionMode.REMOTE_HOST,
                            vncHost = host.trim(),
                            vncPort = p,
                            vncPassword = password,
                        )
                        app.processManager.startVm(vm)
                    },
                    modifier = Modifier.weight(1f),
                ) { Text("Connect Live") }
                if (vncState is VncState.Connected || vncState is VncState.Connecting) {
                    FilledTonalButton(onClick = { app.processManager.stopVm() }) { Text("Disconnect") }
                }
            }
        }

        if (vncState is VncState.Connected) {
            Surface(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp), color = Color.Black) {
                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(16f / 9f)
                        .padding(6.dp)
                        .pointerInput(Unit) {
                            detectTapGestures { tap ->
                                val fbW = app.processManager.vncClient.currentWidth.toFloat().coerceAtLeast(1f)
                                val fbH = app.processManager.vncClient.currentHeight.toFloat().coerceAtLeast(1f)
                                val fit = minOf(size.width / fbW, size.height / fbH)
                                val gx = ((tap.x - (size.width - fbW * fit) / 2f) / fit).coerceIn(0f, fbW - 1f)
                                val gy = ((tap.y - (size.height - fbH * fit) / 2f) / fit).coerceIn(0f, fbH - 1f)
                                app.processManager.vncClient.sendClick(gx.roundToInt(), gy.roundToInt(), 1)
                            }
                        },
                ) {
                    if (frameVersion >= 0L) {
                        app.processManager.vncClient.withBitmap { bmp ->
                            val fbW = bmp.width.toFloat().coerceAtLeast(1f)
                            val fbH = bmp.height.toFloat().coerceAtLeast(1f)
                            val fit = minOf(size.width / fbW, size.height / fbH)
                            drawImage(
                                image = bmp.asImageBitmap(),
                                dstOffset = IntOffset(((size.width - fbW * fit) / 2f).roundToInt(), ((size.height - fbH * fit) / 2f).roundToInt()),
                                dstSize = IntSize((fbW * fit).roundToInt(), (fbH * fit).roundToInt()),
                            )
                        }
                    }
                }
            }
        }
        if (vncState is VncState.Error) {
            InfoTag("Error: ${(vncState as VncState.Error).message}")
        }
    }
}
