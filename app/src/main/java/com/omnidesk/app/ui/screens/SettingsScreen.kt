package com.omnidesk.app.ui.screens

import android.widget.Toast
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.omnidesk.app.AppThemeMode
import com.omnidesk.app.OmniDeskApp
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

        item {
            SectionCard(title = "Full OS Viewer") {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        Text("Show FPS & Status Overlay", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                        Switch(checked = settings.showFpsOverlay, onCheckedChange = { app.preferences.setShowFpsOverlay(it) })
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

        item {
            SectionCard(title = "Alpine 3.21 & QEMU 9.1.2 Runtime", subtitle = "Native ARM64 PRoot + multi-arch QEMU engine") {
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
                                app.nativeLinux.refreshInstalled()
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
                                app.nativeLinux.clearLogs()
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

        item {
            ExpressiveGroupColumn {
                ExpressiveGroupRow(index = 0, count = 2) {
                    Column {
                        Text("OmniDesk v1.2.0", style = MaterialTheme.typography.titleSmall)
                        Text(
                            "Real OS launcher for Android — native ARM64 Linux (Xvnc), Rooted Android PC OS, TinyCore/CorePlus QEMU, Shizuku freeform & Smart TV streaming.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                ExpressiveGroupRow(index = 1, count = 2) {
                    Column {
                        Text("Powered by IsoBox (MIT)", style = MaterialTheme.typography.titleSmall)
                        Text(
                            "Multi-arch QEMU 9.1.2, PRoot, Alpine 3.21.3, EDK2 firmware, and pure-Kotlin RfbClient from github.com/sniff-yt/IsoBox.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}
