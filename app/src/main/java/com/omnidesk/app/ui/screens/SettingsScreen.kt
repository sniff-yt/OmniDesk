package com.omnidesk.app.ui.screens

import android.widget.Toast
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.omnidesk.app.OmniDeskApp
import com.omnidesk.app.desktop.AppThemeMode
import com.omnidesk.app.desktop.DesktopStyle
import com.omnidesk.app.desktop.WallpaperPreset
import com.omnidesk.app.qemu.engine.DeviceProbe
import com.omnidesk.app.ui.components.ExpressiveGroupColumn
import com.omnidesk.app.ui.components.ExpressiveGroupRow
import com.omnidesk.app.ui.components.InfoTag
import com.omnidesk.app.ui.components.SectionCard

@Composable
fun SettingsScreen(app: OmniDeskApp) {
    val context = LocalContext.current
    val settings by app.preferences.state.collectAsState()
    val alpineStatus by app.terminal.alpineStatus.collectAsState()
    val caps = DeviceProbe.probe(context)

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Text("Settings", style = MaterialTheme.typography.headlineSmall)
        }

        // Material 3 Expressive Appearance
        item {
            SectionCard(title = "Material 3 Expressive UI", subtitle = "Dynamic wallpaper colors & spring motion") {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Dynamic Color (Wallpaper)", style = MaterialTheme.typography.titleSmall)
                            Text("Adapts theme palette automatically on Android 12+.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(checked = settings.dynamicColor, onCheckedChange = { app.preferences.setDynamicColor(it) })
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        AppThemeMode.entries.forEach { mode ->
                            FilterChip(
                                selected = settings.themeMode == mode,
                                onClick = { app.preferences.setThemeMode(mode) },
                                label = { Text(mode.label) },
                            )
                        }
                    }
                }
            }
        }

        // Desktop Shell Preferences
        item {
            SectionCard(title = "Desktop Shell Defaults") {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        DesktopStyle.entries.forEach { st ->
                            FilterChip(
                                selected = settings.style == st,
                                onClick = { app.preferences.setStyle(st) },
                                label = { Text(st.label) },
                            )
                        }
                    }
                    Text("Wallpaper", style = MaterialTheme.typography.labelLarge)
                    Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        WallpaperPreset.entries.forEach { wp ->
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier.clickable { app.preferences.setWallpaper(wp) },
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(width = 72.dp, height = 44.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(Brush.linearGradient(wp.colors)),
                                )
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    wp.label.substringBefore(" "),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (settings.wallpaper == wp) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Show FPS & Display Overlay", style = MaterialTheme.typography.titleSmall)
                        }
                        Switch(checked = settings.showFpsOverlay, onCheckedChange = { app.preferences.setShowFpsOverlay(it) })
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Show Desktop Icons", style = MaterialTheme.typography.titleSmall)
                        }
                        Switch(checked = settings.showDesktopIcons, onCheckedChange = { app.preferences.setShowDesktopIcons(it) })
                    }
                    Text("Trackpad Cursor Speed (${"%.1f".format(settings.cursorSpeed)}x)", style = MaterialTheme.typography.labelLarge)
                    Slider(
                        value = settings.cursorSpeed,
                        onValueChange = { app.preferences.setCursorSpeed(it) },
                        valueRange = 0.6f..3.0f,
                    )
                }
            }
        }

        // IsoBox Runtime Diagnostics
        item {
            SectionCard(title = "IsoBox QEMU Runtime", subtitle = "Bundled Alpine Linux 3.21.3 (aarch64) + multi-arch QEMU 9.1.2") {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        InfoTag("RAM: ${caps.totalRamMb} MB")
                        InfoTag("Cores: ${caps.cpuCores}")
                        InfoTag("Free: ${"%.1f".format(caps.freeStorageGb)} GB")
                        InfoTag("KVM: ${if (caps.hasKvmAccess) "YES" else "TCG"}")
                        InfoTag("PRoot: ${if (alpineStatus.canExecProot) "Ready" else "Missing"}")
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilledTonalButton(
                            onClick = {
                                app.terminal.resetAlpine()
                                Toast.makeText(context, "Re-extracting Alpine + QEMU…", Toast.LENGTH_SHORT).show()
                            },
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(Icons.Rounded.Refresh, null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Repair Runtime")
                        }
                        FilledTonalButton(
                            onClick = {
                                app.processManager.clearLogs()
                                Toast.makeText(context, "Logs cleared", Toast.LENGTH_SHORT).show()
                            },
                        ) {
                            Icon(Icons.Rounded.DeleteSweep, null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Logs")
                        }
                    }
                }
            }
        }

        // Attribution
        item {
            ExpressiveGroupColumn {
                ExpressiveGroupRow(index = 0, count = 2) {
                    Column {
                        Text("OmniDesk v1.0.0", style = MaterialTheme.typography.titleSmall)
                        Text(
                            "Universal DeX & Linux-style desktop shell with real VirtualDisplay + IsoBox QEMU 9.1.2 Test Lab.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                ExpressiveGroupRow(index = 1, count = 2) {
                    Column {
                        Text("Powered by IsoBox (MIT)", style = MaterialTheme.typography.titleSmall)
                        Text(
                            "Multi-arch QEMU 9.1.2, PRoot, Alpine 3.21.3, EDK2 firmware, and pure-Kotlin RfbClient ported from github.com/sniff-yt/IsoBox.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}
