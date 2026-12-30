package com.omnidesk.app.ui.screens

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.rounded.Android
import androidx.compose.material.icons.rounded.DeveloperBoard
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Stop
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
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
import androidx.documentfile.provider.DocumentFile
import com.omnidesk.app.FullOsActivity
import com.omnidesk.app.OmniDeskApp
import com.omnidesk.app.linux.LinuxDesktopEnv
import com.omnidesk.app.linux.NativeLinuxState
import com.omnidesk.app.qemu.data.LogLevel
import com.omnidesk.app.qemu.data.VmConfig
import com.omnidesk.app.qemu.data.VmExecutionMode
import com.omnidesk.app.qemu.data.VmStatus
import com.omnidesk.app.qemu.engine.DownloadState
import com.omnidesk.app.qemu.engine.IsoDownloader
import com.omnidesk.app.qemu.vnc.VncState
import com.omnidesk.app.qemu.vnc.X11Keysyms
import com.omnidesk.app.ui.components.CodeSnippetBox
import com.omnidesk.app.ui.components.ExpressiveGroupColumn
import com.omnidesk.app.ui.components.ExpressiveGroupRow
import com.omnidesk.app.ui.components.InfoTag
import com.omnidesk.app.ui.components.SectionCard
import com.omnidesk.app.ui.components.StatusPill
import java.io.File
import kotlin.math.roundToInt

private enum class LabMode(val label: String) {
    NATIVE_LINUX("Native Linux"),
    ISOBOX_QEMU("Android PC / QEMU"),
    REMOTE_VNC("Remote VNC"),
}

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
                Text("Real OS Launcher", style = MaterialTheme.typography.headlineSmall)
                Text(
                    "100% real bootable OSes — native ARM64 Linux (Xvnc) and QEMU Android PC OS (Rooted) / TinyCore / CorePlus.",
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
                                        LabMode.ISOBOX_QEMU -> Icons.Rounded.Android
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
        Surface(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(24.dp), color = Color.Black) {
            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                    StatusPill(
                        label = when {
                            vncState is VncState.Connected -> "LIVE · ${(vncState as VncState.Connected).width}×${(vncState as VncState.Connected).height}"
                            st.state == NativeLinuxState.INSTALLING -> "INSTALLING…"
                            st.state == NativeLinuxState.BOOTING -> "BOOTING…"
                            else -> st.selectedEnv.label
                        },
                        containerColor = if (vncState is VncState.Connected) Color(0xFF14532D) else Color(0xFF1E293B),
                        contentColor = if (vncState is VncState.Connected) Color(0xFF86EFAC) else Color.White,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        IconButton(
                            onClick = {
                                context.startActivity(Intent(context, FullOsActivity::class.java).apply { putExtra("source", "linux") })
                            },
                            modifier = Modifier.size(32.dp),
                        ) { Icon(Icons.Rounded.Fullscreen, "Fullscreen OS", tint = Color.White, modifier = Modifier.size(20.dp)) }
                        if (st.state == NativeLinuxState.RUNNING || st.state == NativeLinuxState.BOOTING || st.state == NativeLinuxState.INSTALLING) {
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
                        st.state == NativeLinuxState.INSTALLING || st.state == NativeLinuxState.BOOTING -> {
                            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                ContainedLoadingIndicator(modifier = Modifier.size(48.dp))
                                Text(st.message, color = Color.White, fontSize = 12.sp)
                            }
                        }
                        else -> {
                            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Icon(Icons.Rounded.DeveloperBoard, null, tint = Color(0xFF4ADE80), modifier = Modifier.size(34.dp))
                                Text("Native ARM64 Linux (Alpine 3.21 + Xvnc)", color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                                Text(
                                    "Tap Install once — after install completes, the button switches immediately to Boot.",
                                    color = Color(0xFF94A3B8),
                                    fontSize = 11.sp,
                                )
                            }
                        }
                    }
                }
            }
        }

        SectionCard(
            title = "Linux Desktop Environments",
            subtitle = "Real X11 sessions running natively on your phone CPU",
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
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
                        label = { Text("+ Firefox") },
                    )
                }

                ExpressiveGroupColumn {
                    LinuxDesktopEnv.entries.forEachIndexed { idx, env ->
                        val installed = (st.installedEnvs.contains(env) && st.vncServerInstalled) || app.nativeLinux.isEnvInstalled(env)
                        val isBusy = st.state == NativeLinuxState.INSTALLING || st.state == NativeLinuxState.BOOTING
                        ExpressiveGroupRow(index = idx, count = LinuxDesktopEnv.entries.size, containerColor = MaterialTheme.colorScheme.surfaceContainerHigh) {
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Text(env.label, style = MaterialTheme.typography.titleSmall)
                                        if (installed) StatusPill("INSTALLED", Color(0xFFDCFCE7), Color(0xFF166534))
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
                                            context.startActivity(Intent(context, FullOsActivity::class.java).apply { putExtra("source", "linux") })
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
                title = "Live Install & Boot Log",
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
            runCatching { context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            val vm = vms.firstOrNull() ?: return@rememberLauncherForActivityResult
            val docName = DocumentFile.fromSingleUri(context, uri)?.name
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
                app.vmRepository.upsertVm(vm.copy(isoUri = uri.toString(), isoPathOverride = dest.absolutePath, isoDisplayName = safeName))
                Toast.makeText(context, "Imported $safeName into ${vm.name}", Toast.LENGTH_SHORT).show()
            } else {
                app.vmRepository.upsertVm(vm.copy(isoUri = uri.toString(), isoDisplayName = safeName))
                Toast.makeText(context, "Copy failed (${copied.exceptionOrNull()?.message}); will retry on boot.", Toast.LENGTH_LONG).show()
            }
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // Real QEMU Framebuffer Screen
        Surface(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(24.dp), color = Color.Black) {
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
                            onClick = { context.startActivity(Intent(context, FullOsActivity::class.java).apply { putExtra("source", "qemu") }) },
                            modifier = Modifier.size(30.dp),
                        ) { Icon(Icons.Rounded.Fullscreen, "Fullscreen OS", tint = Color.White, modifier = Modifier.size(18.dp)) }
                        IconButton(
                            onClick = { app.processManager.vncClient.sendKeyCombo(X11Keysyms.CONTROL_L, X11Keysyms.ALT_L, X11Keysyms.DELETE) },
                            modifier = Modifier.size(30.dp),
                        ) { Icon(Icons.Rounded.RestartAlt, "Ctrl+Alt+Del", tint = Color.White, modifier = Modifier.size(18.dp)) }
                        if (vmStatus == VmStatus.RUNNING || vmStatus == VmStatus.STARTING) {
                            IconButton(onClick = { app.processManager.stopVm() }, modifier = Modifier.size(30.dp)) {
                                Icon(Icons.Rounded.Stop, "Stop VM", tint = Color(0xFFF87171), modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }

                Box(
                    modifier = Modifier.fillMaxWidth().aspectRatio(16f / 10f).clip(RoundedCornerShape(14.dp)).background(Color(0xFF05070B)),
                    contentAlignment = Alignment.Center,
                ) {
                    when (vncState) {
                        is VncState.Connected -> {
                            Canvas(
                                modifier = Modifier.fillMaxSize().pointerInput(Unit) {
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
                            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Icon(Icons.Rounded.Android, null, tint = Color(0xFF38BDF8), modifier = Modifier.size(34.dp))
                                Text("Rooted Android PC & Linux QEMU 9.1.2", color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                                Text(
                                    "Boot Android-x86 9.0-r2 (built-in su root), Bliss OS 16, TinyCore (26 MB GUI), or CorePlus (276 MB GUI).",
                                    color = Color(0xFF94A3B8),
                                    fontSize = 11.sp,
                                )
                            }
                        }
                    }
                }

                if (vncState is VncState.Connected) {
                    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        OutlinedTextField(
                            value = keyInput,
                            onValueChange = { keyInput = it },
                            placeholder = { Text("Send command/text to VM…", fontSize = 12.sp) },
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
                        listOf("Esc" to X11Keysyms.ESCAPE, "Tab" to X11Keysyms.TAB, "Enter" to X11Keysyms.RETURN, "Alt+F1" to -1).forEach { (lbl, ks) ->
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = Color(0xFF1E293B),
                                modifier = Modifier.clickable {
                                    if (ks == -1) app.processManager.vncClient.sendKeyCombo(X11Keysyms.ALT_L, X11Keysyms.F1)
                                    else app.processManager.vncClient.sendKeyTap(ks)
                                },
                            ) {
                                Text(lbl, color = Color.White, fontSize = 11.sp, modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp))
                            }
                        }
                    }
                }
            }
        }

        // VM Profiles (Debian replaced with Rooted Android PC OS + Bliss OS 16!)
        SectionCard(
            title = "Bootable OS Profiles",
            subtitle = "Up to 8 parallel resumable streams · button switches to Boot once ready",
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
                    val dl = downloads[vm.id] ?: app.isoDownloader.stateFor(vm.id, vm.isoDisplayName)
                    val isoReady = (isoFile.exists() && isoFile.length() > 1024L * 1024L) || dl is DownloadState.Completed
                    val resumableBytes = if (!isoReady) app.isoDownloader.getResumableBytes(vm.isoDisplayName) else 0L
                    val runningThis = activeVm?.id == vm.id && (vmStatus == VmStatus.RUNNING || vmStatus == VmStatus.STARTING)

                    ExpressiveGroupRow(index = idx, count = vms.size, containerColor = MaterialTheme.colorScheme.surfaceContainerHigh) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Text(vm.name, style = MaterialTheme.typography.titleSmall)
                                        if (isoReady) StatusPill("READY", Color(0xFFDCFCE7), Color(0xFF166534))
                                    }
                                    Text(
                                        "${vm.ramMb} MB RAM · ${vm.cpuCores} vCPU · ${if (isoReady) "ISO ready" else vm.isoDisplayName}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                when {
                                    runningThis -> {
                                        FilledTonalButton(onClick = { app.processManager.stopVm() }) {
                                            Icon(Icons.Rounded.Stop, null, modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(4.dp))
                                            Text("Stop")
                                        }
                                    }
                                    isoReady || vm.isoUri.startsWith("content://") || vm.isoPathOverride.startsWith("content://") -> {
                                        Button(onClick = {
                                            app.processManager.startVm(vm)
                                            context.startActivity(Intent(context, FullOsActivity::class.java).apply { putExtra("source", "qemu") })
                                        }) {
                                            Icon(Icons.Rounded.PlayArrow, null, modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(4.dp))
                                            Text("Boot")
                                        }
                                    }
                                    dl is DownloadState.Downloading -> {
                                        FilledTonalButton(onClick = { app.isoDownloader.pauseDownload(dl.id) }) {
                                            Icon(Icons.Rounded.Pause, null, modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(4.dp))
                                            Text("Pause")
                                        }
                                    }
                                    vm.cloudIsoUrl.isNotBlank() -> {
                                        val label = when {
                                            dl is DownloadState.Failed -> "Retry"
                                            dl is DownloadState.Paused || resumableBytes > 0L -> "Resume"
                                            else -> "Install"
                                        }
                                        FilledTonalButton(onClick = {
                                            app.isoDownloader.startDownload(id = vm.id, url = vm.cloudIsoUrl, fileName = vm.isoDisplayName)
                                        }) {
                                            Icon(Icons.Rounded.Download, null, modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(4.dp))
                                            Text(label)
                                        }
                                    }
                                    else -> {
                                        FilledTonalButton(onClick = onOpenCatalog) { Text("Catalog") }
                                    }
                                }
                            }
                            when (dl) {
                                is DownloadState.Downloading -> {
                                    LinearWavyProgressIndicator(progress = { dl.progress ?: 0.25f }, modifier = Modifier.fillMaxWidth())
                                    val mb = dl.downloadedBytes / (1024f * 1024f)
                                    val total = if (dl.totalBytes > 0L) "%.1f MB".format(dl.totalBytes / (1024f * 1024f)) else "?"
                                    val speed = "%.1f MB/s".format(dl.bytesPerSec / (1024f * 1024f))
                                    val eta = IsoDownloader.formatEta(dl.etaSeconds)
                                    val note = if (dl.statusNote.isNotBlank()) " · ${dl.statusNote}" else ""
                                    val etaPart = if (eta.isNotBlank()) " · $eta" else ""
                                    Text(
                                        "%.1f / %s · %s · %d stream(s)%s%s".format(mb, total, speed, dl.streams, etaPart, note),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                }
                                is DownloadState.Paused -> {
                                    LinearWavyProgressIndicator(progress = { dl.progress ?: 0f }, modifier = Modifier.fillMaxWidth())
                                    val mb = dl.downloadedBytes / (1024f * 1024f)
                                    val total = if (dl.totalBytes > 0L) "%.1f MB".format(dl.totalBytes / (1024f * 1024f)) else "?"
                                    Text(
                                        "Paused at %.1f / %s — tap Resume to continue".format(mb, total),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                is DownloadState.Failed -> {
                                    Text("Download failed: ${dl.message}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                                }
                                else -> if (resumableBytes > 0L) {
                                    Text(
                                        "Partial download saved (%.1f MB) — tap Resume".format(resumableBytes / (1024f * 1024f)),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Android PC Root & Magisk Kit
        val magiskState = downloads["magisk-root"] ?: app.isoDownloader.stateFor("magisk-root", "Magisk-v31.1.apk")
        val magiskFile = app.isoDownloader.getLocalFile("Magisk-v31.1.apk")
        val magiskReady = (magiskFile.exists() && magiskFile.length() > 1024L * 1024L) || magiskState is DownloadState.Completed
        SectionCard(
            title = "Root Kit for Android PC OS",
            subtitle = "Built-in su root on Android-x86 9.0-r2 + official Magisk v31.1 APK",
            trailing = { Icon(Icons.Rounded.Security, null, tint = MaterialTheme.colorScheme.primary) },
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "Android-x86 9.0-r2 includes native root (su) out of the box! Press Alt+F1 inside the VM for a root shell (Alt+F7 returns to GUI), or append DEBUG=2 in GRUB to boot directly into root.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                CodeSnippetBox(
                    label = "Verify root inside Android PC OS (Alt+F1 TTY)",
                    code = "su\nid\n# Expected: uid=0(root) gid=0(root)",
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    when {
                        magiskReady -> {
                            StatusPill("Magisk v31.1 saved in /isos", Color(0xFFDCFCE7), Color(0xFF166534))
                        }
                        magiskState is DownloadState.Downloading -> {
                            FilledTonalButton(onClick = { app.isoDownloader.pauseDownload(magiskState.id) }) {
                                Icon(Icons.Rounded.Pause, null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Pause")
                            }
                        }
                        else -> {
                            val label = if (magiskState is DownloadState.Failed) "Retry Magisk v31.1 (10.2 MB)" else "Download Magisk v31.1 (10.2 MB)"
                            FilledTonalButton(onClick = {
                                app.isoDownloader.startDownload(
                                    id = "magisk-root",
                                    url = "https://github.com/topjohnwu/Magisk/releases/download/v31.1/Magisk-v31.1.apk",
                                    fileName = "Magisk-v31.1.apk",
                                )
                            }) {
                                Icon(Icons.Rounded.Download, null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(label)
                            }
                        }
                    }
                }
                when (magiskState) {
                    is DownloadState.Downloading -> {
                        LinearWavyProgressIndicator(progress = { magiskState.progress ?: 0.3f }, modifier = Modifier.fillMaxWidth())
                        val mb = magiskState.downloadedBytes / (1024f * 1024f)
                        val total = if (magiskState.totalBytes > 0L) "%.1f MB".format(magiskState.totalBytes / (1024f * 1024f)) else "?"
                        val speed = "%.1f MB/s".format(magiskState.bytesPerSec / (1024f * 1024f))
                        Text(
                            "%.1f / %s · %s · %d stream(s)".format(mb, total, speed, magiskState.streams),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                    is DownloadState.Failed -> {
                        Text("Download failed: ${magiskState.message}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                    }
                    else -> Unit
                }
            }
        }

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
            subtitle = "Connect live over RFB/TCP to a running OS on this phone or your PC.",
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
                        val vm = VmConfig(name = "Remote $host:$p", executionMode = VmExecutionMode.REMOTE_HOST, vncHost = host.trim(), vncPort = p, vncPassword = password)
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
                    modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f).padding(6.dp).pointerInput(Unit) {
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
