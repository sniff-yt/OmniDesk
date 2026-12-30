package com.omnidesk.app.ui.screens

import android.content.Intent
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.material.icons.rounded.Cast
import androidx.compose.material.icons.rounded.DeveloperBoard
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.omnidesk.app.FullOsActivity
import com.omnidesk.app.OmniDeskApp
import com.omnidesk.app.linux.LinuxDesktopEnv
import com.omnidesk.app.linux.NativeLinuxState
import com.omnidesk.app.qemu.data.VmStatus
import com.omnidesk.app.qemu.vnc.VncState
import com.omnidesk.app.tv.TvDiscoveryManager
import com.omnidesk.app.ui.components.ExpressiveGroupColumn
import com.omnidesk.app.ui.components.ExpressiveGroupRow
import com.omnidesk.app.ui.components.InfoTag
import com.omnidesk.app.ui.components.SectionCard
import com.omnidesk.app.ui.components.ShapeIconAvatar
import com.omnidesk.app.ui.components.StatusPill

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun HomeScreen(
    app: OmniDeskApp,
    onOpenTab: (Int) -> Unit,
    onOpenLabMode: (String) -> Unit = { onOpenTab(1) },
) {
    val context = LocalContext.current
    val displays by app.displayController.displays.collectAsState()
    val projectedId by app.displayController.projectedDisplayId.collectAsState()
    val shizukuStatus by app.shizukuBridge.status.collectAsState()
    val lanStatus by app.lanServer.status.collectAsState()
    val vmStatus by app.processManager.vmStatus.collectAsState()
    val linuxStatus by app.nativeLinux.status.collectAsState()
    val linuxVnc by app.nativeLinux.vncClient.state.collectAsState()
    val qemuVnc by app.processManager.vncClient.state.collectAsState()
    val alpineStatus by app.terminal.alpineStatus.collectAsState()
    val device = app.detectedDevice
    val profile = device.matchedProfile

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        // Real OS Hero Card
        item {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(32.dp),
                color = MaterialTheme.colorScheme.primaryContainer,
            ) {
                Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        ShapeIconAvatar(
                            polygon = MaterialShapes.Cookie9Sided,
                            icon = Icons.Rounded.DeveloperBoard,
                            containerColor = MaterialTheme.colorScheme.primary,
                            iconTint = MaterialTheme.colorScheme.onPrimary,
                            size = 56.dp,
                            iconSize = 28.dp,
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                "OmniDesk",
                                style = MaterialTheme.typography.headlineSmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                            )
                            Text(
                                "${device.marketName} · ${device.detectedSkin}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                        StatusPill(
                            label = "Android ${device.androidVersion}",
                            containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.65f),
                            contentColor = MaterialTheme.colorScheme.onSurface,
                        )
                        StatusPill(
                            label = "DP Alt: ${profile.dpAltMode.label}",
                            containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.65f),
                            contentColor = MaterialTheme.colorScheme.onSurface,
                        )
                        StatusPill(
                            label = "Real OS Only",
                            containerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.18f),
                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                    }

                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = { onOpenLabMode("native_linux") },
                            modifier = Modifier.weight(1f).height(50.dp),
                            shape = RoundedCornerShape(18.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary,
                            ),
                        ) {
                            Icon(Icons.Rounded.PlayArrow, null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Linux OS", maxLines = 1)
                        }
                        FilledTonalButton(
                            onClick = { onOpenLabMode("qemu") },
                            modifier = Modifier.weight(1f).height(50.dp),
                            shape = RoundedCornerShape(18.dp),
                        ) {
                            Icon(Icons.Rounded.Android, null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Android PC", maxLines = 1)
                        }
                    }

                    if (linuxVnc is VncState.Connected || qemuVnc is VncState.Connected) {
                        val isQemu = qemuVnc is VncState.Connected
                        FilledTonalButton(
                            onClick = {
                                context.startActivity(
                                    Intent(context, FullOsActivity::class.java).apply {
                                        putExtra("source", if (isQemu) "qemu" else "linux")
                                    },
                                )
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text("Resume Live ${if (isQemu) "QEMU" else "Linux"} Session Fullscreen")
                        }
                    }
                }
            }
        }

        // Quick Native Linux Status
        item {
            SectionCard(
                title = "Native ARM64 Linux Desktops",
                subtitle = "Runs directly in bundled Alpine 3.21.3 + PRoot + Xvnc",
            ) {
                ExpressiveGroupColumn {
                    LinuxDesktopEnv.entries.forEachIndexed { idx, env ->
                        val installed = (linuxStatus.installedEnvs.contains(env) && linuxStatus.vncServerInstalled) || app.nativeLinux.isEnvInstalled(env)
                        ExpressiveGroupRow(index = idx, count = LinuxDesktopEnv.entries.size, containerColor = MaterialTheme.colorScheme.surfaceContainerHigh) {
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(env.label, style = MaterialTheme.typography.titleSmall)
                                    Text(env.approxSizeLabel, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                if (installed) {
                                    Button(
                                        onClick = {
                                            app.nativeLinux.bootDesktop(env)
                                            context.startActivity(Intent(context, FullOsActivity::class.java).apply { putExtra("source", "linux") })
                                        },
                                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                                    ) { Text("Boot") }
                                } else {
                                    FilledTonalButton(
                                        onClick = {
                                            app.nativeLinux.selectEnv(env)
                                            onOpenLabMode("native_linux")
                                        },
                                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                                    ) { Text("Install") }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Connected Displays (External HDMI / DP / Miracast -> RealOsPresentation)
        item {
            val externalDisplays = displays.filter { !it.isPrimary }
            SectionCard(
                title = "External Monitors & TVs",
                subtitle = if (externalDisplays.isEmpty()) {
                    "Plug in HDMI/DP or connect wirelessly to Google TV, Samsung TV, LG, Fire TV & Roku"
                } else {
                    "${externalDisplays.size} external display(s) ready to project live OS"
                },
                trailing = {
                    FilledTonalButton(
                        onClick = { TvDiscoveryManager.openSystemWirelessCast(context) },
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    ) {
                        Icon(Icons.Rounded.Cast, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("TV / Cast", fontSize = 12.sp)
                    }
                },
            ) {
                if (externalDisplays.isEmpty()) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        InfoTag("Phone: ${displays.firstOrNull()?.let { "${it.width}×${it.height}" } ?: "Primary"}")
                        InfoTag(if (lanStatus.running) "TV Stream: ${lanStatus.tvUrl}" else "No HDMI hub detected")
                    }
                } else {
                    ExpressiveGroupColumn {
                        externalDisplays.forEachIndexed { idx, d ->
                            val active = projectedId == d.displayId
                            ExpressiveGroupRow(index = idx, count = externalDisplays.size, containerColor = MaterialTheme.colorScheme.surfaceContainerHigh) {
                                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text("${d.name} (#${d.displayId})", style = MaterialTheme.typography.titleSmall)
                                        Text(
                                            "${d.width}×${d.height} · ${d.dpi} dpi · ${d.refreshRate.toInt()} Hz",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    if (active) {
                                        FilledTonalButton(onClick = { app.displayController.dismissExternal() }) {
                                            Icon(Icons.Rounded.Stop, null, modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(4.dp))
                                            Text("Stop")
                                        }
                                    } else {
                                        Button(onClick = { app.displayController.projectToDisplay(d.displayId) }) {
                                            Text("Project OS")
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // System Subsystems
        item {
            ExpressiveGroupColumn {
                ExpressiveGroupRow(index = 0, count = 3, onClick = { onOpenTab(2) }) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        ShapeIconAvatar(
                            polygon = MaterialShapes.Clover4Leaf,
                            icon = Icons.Rounded.Wifi,
                            containerColor = if (lanStatus.running) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
                            iconTint = MaterialTheme.colorScheme.primary,
                            size = 42.dp,
                            iconSize = 20.dp,
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Smart TV & Wi-Fi Receiver", style = MaterialTheme.typography.titleSmall)
                            Text(
                                if (lanStatus.running) "${lanStatus.tvUrl} · ${lanStatus.connectedViewers} viewer(s)"
                                else "Stream real Linux / Android PC to Google TV, Samsung TV, LG & more",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        StatusPill(
                            label = if (lanStatus.running) "LIVE" else "OFF",
                            containerColor = if (lanStatus.running) Color(0xFFDCFCE7) else MaterialTheme.colorScheme.surfaceContainerHigh,
                            contentColor = if (lanStatus.running) Color(0xFF166534) else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                ExpressiveGroupRow(index = 1, count = 3, onClick = { onOpenTab(2) }) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        ShapeIconAvatar(
                            polygon = MaterialShapes.Pill,
                            icon = Icons.Rounded.Security,
                            containerColor = if (shizukuStatus.isReady) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
                            iconTint = MaterialTheme.colorScheme.secondary,
                            size = 42.dp,
                            iconSize = 20.dp,
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Shizuku Freeform Engine", style = MaterialTheme.typography.titleSmall)
                            Text(
                                when {
                                    shizukuStatus.isReady -> "Connected · Real multi-window flags ready"
                                    shizukuStatus.binderAlive -> "Running · Tap to grant permission"
                                    else -> "Optional · Unlocks freeform windowing on all OEMs"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        StatusPill(
                            label = if (shizukuStatus.isReady) "READY" else "SETUP",
                            containerColor = if (shizukuStatus.isReady) Color(0xFFDCFCE7) else MaterialTheme.colorScheme.surfaceContainerHigh,
                            contentColor = if (shizukuStatus.isReady) Color(0xFF166534) else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                ExpressiveGroupRow(index = 2, count = 3, onClick = { onOpenLabMode("qemu") }) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        ShapeIconAvatar(
                            polygon = MaterialShapes.SoftBurst,
                            icon = Icons.Rounded.Tv,
                            containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                            iconTint = MaterialTheme.colorScheme.tertiary,
                            size = 42.dp,
                            iconSize = 20.dp,
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Bundled QEMU 9.1.2 Runtime", style = MaterialTheme.typography.titleSmall)
                            Text(
                                if (vmStatus == VmStatus.RUNNING || linuxStatus.state == NativeLinuxState.RUNNING) "Real OS running live"
                                else if (alpineStatus.qemuInstalledInAlpine) "Alpine ${alpineStatus.version} + multi-arch QEMU ready"
                                else "Ready to extract Alpine 3.21 + QEMU on first run",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        StatusPill(
                            label = if (vmStatus == VmStatus.RUNNING) "LIVE" else "QEMU",
                            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                            contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}
