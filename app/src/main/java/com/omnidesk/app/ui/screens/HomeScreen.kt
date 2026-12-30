package com.omnidesk.app.ui.screens

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Cast
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DesktopWindows
import androidx.compose.material.icons.rounded.DeveloperBoard
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Science
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Stop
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.omnidesk.app.DesktopActivity
import com.omnidesk.app.OmniDeskApp
import com.omnidesk.app.desktop.DesktopStyle
import com.omnidesk.app.oem.OemCompatibility
import com.omnidesk.app.qemu.data.VmStatus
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
    val settings by app.preferences.state.collectAsState()
    val displays by app.displayController.displays.collectAsState()
    val projectedId by app.displayController.projectedDisplayId.collectAsState()
    val shizukuStatus by app.shizukuBridge.status.collectAsState()
    val lanStatus by app.lanServer.status.collectAsState()
    val vmStatus by app.processManager.vmStatus.collectAsState()
    val alpineStatus by app.terminal.alpineStatus.collectAsState()
    val device = app.detectedDevice
    val profile = device.matchedProfile

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        // Brand & Detected Device Hero Card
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
                            icon = Icons.Rounded.DesktopWindows,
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
                            label = settings.style.label,
                            containerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.2f),
                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                    }

                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = { context.startActivity(Intent(context, DesktopActivity::class.java)) },
                            modifier = Modifier.weight(1f).height(48.dp),
                            shape = RoundedCornerShape(16.dp),
                            contentPadding = PaddingValues(horizontal = 8.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary,
                            ),
                        ) {
                            Icon(Icons.Rounded.PlayArrow, null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Boot OS", maxLines = 1, fontSize = 13.sp)
                        }
                        FilledTonalButton(
                            onClick = { onOpenLabMode("native_linux") },
                            modifier = Modifier.weight(1f).height(48.dp),
                            shape = RoundedCornerShape(16.dp),
                            contentPadding = PaddingValues(horizontal = 8.dp),
                        ) {
                            Icon(Icons.Rounded.DeveloperBoard, null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Linux GUI", maxLines = 1, fontSize = 13.sp)
                        }
                        FilledTonalButton(
                            onClick = { onOpenLabMode("qemu") },
                            modifier = Modifier.weight(1f).height(48.dp),
                            shape = RoundedCornerShape(16.dp),
                            contentPadding = PaddingValues(horizontal = 8.dp),
                        ) {
                            Icon(Icons.Rounded.Science, null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("QEMU VM", maxLines = 1, fontSize = 13.sp)
                        }
                    }
                }
            }
        }

        // Desktop Distro Theme Carousel
        item {
            SectionCard(
                title = "Desktop Styles",
                subtitle = "Switch between Samsung DeX and Linux desktop layouts",
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    DesktopStyle.entries.forEach { style ->
                        val selected = style == settings.style
                        Column(
                            modifier = Modifier
                                .width(152.dp)
                                .clip(RoundedCornerShape(20.dp))
                                .background(
                                    if (selected) MaterialTheme.colorScheme.secondaryContainer
                                    else MaterialTheme.colorScheme.surfaceContainerHigh,
                                )
                                .border(
                                    width = if (selected) 2.dp else 0.dp,
                                    color = if (selected) MaterialTheme.colorScheme.primary else Color.Transparent,
                                    shape = RoundedCornerShape(20.dp),
                                )
                                .clickable { app.preferences.setStyle(style) }
                                .padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            // Live miniature layout preview representing the real taskbar/dock arrangement
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(74.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(Brush.linearGradient(style.defaultWallpaper.colors)),
                            ) {
                                // Mini window
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.Center)
                                        .size(width = 72.dp, height = 38.dp)
                                        .clip(RoundedCornerShape(5.dp))
                                        .background(style.windowChromeColor.copy(alpha = 0.9f)),
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(8.dp)
                                            .background(Color.White.copy(alpha = 0.14f)),
                                    )
                                }
                                if (style == DesktopStyle.UBUNTU_GNOME || style == DesktopStyle.ELEMENTARY_OS) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(8.dp)
                                            .background(style.panelColor),
                                    )
                                }
                                if (style == DesktopStyle.UBUNTU_GNOME) {
                                    Box(
                                        modifier = Modifier
                                            .padding(top = 8.dp)
                                            .width(12.dp)
                                            .height(66.dp)
                                            .background(style.panelColor),
                                    )
                                } else {
                                    val floating = style == DesktopStyle.PIXEL_DESK || style == DesktopStyle.ELEMENTARY_OS
                                    Box(
                                        modifier = Modifier
                                            .align(Alignment.BottomCenter)
                                            .padding(bottom = if (floating) 4.dp else 0.dp)
                                            .width(if (floating) 84.dp else 132.dp)
                                            .height(10.dp)
                                            .clip(RoundedCornerShape(if (floating) 999.dp else 0.dp))
                                            .background(style.panelColor),
                                    )
                                }
                                if (selected) {
                                    Icon(
                                        Icons.Rounded.CheckCircle,
                                        null,
                                        tint = Color.White,
                                        modifier = Modifier.align(Alignment.TopEnd).padding(5.dp).size(16.dp),
                                    )
                                }
                            }
                            Text(style.label, style = MaterialTheme.typography.titleSmall, maxLines = 1)
                            Text(
                                style.subtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }

        // Connected Displays (Live DisplayManager)
        item {
            val externalDisplays = displays.filter { !it.isPrimary && !it.isVirtual }
            SectionCard(
                title = "Connected Displays",
                subtitle = if (externalDisplays.isEmpty()) {
                    "Plug in HDMI/DP or connect wirelessly to Google TV, Samsung TV, LG, Fire TV & Roku"
                } else {
                    "${externalDisplays.size} external monitor(s) ready"
                },
                trailing = {
                    FilledTonalButton(
                        onClick = { com.omnidesk.app.tv.TvDiscoveryManager.openSystemWirelessCast(context) },
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    ) {
                        Icon(Icons.Rounded.Cast, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("TV / Cast", fontSize = 12.sp)
                    }
                },
            ) {
                if (externalDisplays.isEmpty()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        InfoTag("Primary: ${displays.firstOrNull()?.let { "${it.width}×${it.height}" } ?: "Phone"}")
                        InfoTag(if (lanStatus.running) "LAN: ${lanStatus.url}" else "No HDMI hub detected")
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
                                            Text("Project DeX")
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // System Subsystems Status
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
                            Text("Wi-Fi Browser Receiver", style = MaterialTheme.typography.titleSmall)
                            Text(
                                if (lanStatus.running) "${lanStatus.url} · ${lanStatus.connectedViewers} viewer(s)"
                                else "Best for Redmi, Vivo, Oppo & USB 2.0 phones",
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
                                    shizukuStatus.isReady -> "Connected · Real multi-window app launch ready"
                                    shizukuStatus.binderAlive -> "Running · Tap to grant permission"
                                    else -> "Optional · Unlocks real installed apps on external displays"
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
                ExpressiveGroupRow(index = 2, count = 3, onClick = { onOpenTab(1) }) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        ShapeIconAvatar(
                            polygon = MaterialShapes.SoftBurst,
                            icon = Icons.Rounded.DeveloperBoard,
                            containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                            iconTint = MaterialTheme.colorScheme.tertiary,
                            size = 42.dp,
                            iconSize = 20.dp,
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text("IsoBox QEMU 9.1.2 Engine", style = MaterialTheme.typography.titleSmall)
                            Text(
                                if (vmStatus == VmStatus.RUNNING) "VM Active · View live framebuffer in Test Lab"
                                else if (alpineStatus.qemuInstalledInAlpine) "Alpine ${alpineStatus.version} + multi-arch QEMU bundled"
                                else "Extracting Alpine 3.21 + QEMU runtime on first run",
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
