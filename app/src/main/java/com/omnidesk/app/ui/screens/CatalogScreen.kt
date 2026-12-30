package com.omnidesk.app.ui.screens

import android.content.Intent
import android.net.Uri
import android.widget.Toast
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
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.OpenInBrowser
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.omnidesk.app.OmniDeskApp
import com.omnidesk.app.qemu.data.IsoCatalog
import com.omnidesk.app.qemu.data.IsoCategory
import com.omnidesk.app.qemu.data.VmConfig
import com.omnidesk.app.qemu.data.VmExecutionMode
import com.omnidesk.app.qemu.engine.DownloadState
import com.omnidesk.app.qemu.engine.IsoDownloader
import com.omnidesk.app.ui.components.ExpressiveGroupColumn
import com.omnidesk.app.ui.components.ExpressiveGroupRow
import com.omnidesk.app.ui.components.InfoTag
import com.omnidesk.app.ui.components.StatusPill

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun CatalogScreen(
    app: OmniDeskApp,
    onBootInLab: () -> Unit,
) {
    val context = LocalContext.current
    val downloadStates by app.isoDownloader.states.collectAsState()
    var selectedCategory by remember { mutableStateOf(IsoCategory.ALL) }
    var search by remember { mutableStateOf("") }

    val entries = remember(selectedCategory, search) {
        IsoCatalog.entries.filter { entry ->
            val catOk = selectedCategory == IsoCategory.ALL || entry.category == selectedCategory
            val qOk = search.isBlank() ||
                entry.name.contains(search, ignoreCase = true) ||
                entry.description.contains(search, ignoreCase = true)
            catOk && qOk
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("IsoBox OS & Linux Catalog", style = MaterialTheme.typography.headlineSmall)
                Text(
                    "Download legal open-source Linux, Android-x86, BSD & utility ISOs to boot live inside the QEMU Test Lab.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = search,
                    onValueChange = { search = it },
                    placeholder = { Text("Search Android-x86, Bliss OS, TinyCore, Alpine, Arch…") },
                    leadingIcon = { Icon(Icons.Rounded.Search, null) },
                    singleLine = true,
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    IsoCategory.entries.forEach { cat ->
                        FilterChip(
                            selected = selectedCategory == cat,
                            onClick = { selectedCategory = cat },
                            label = { Text(cat.label) },
                        )
                    }
                }
            }
        }

        item {
            ExpressiveGroupColumn {
                entries.forEachIndexed { idx, entry ->
                    val state = downloadStates[entry.id] ?: app.isoDownloader.stateFor(entry.id, entry.fileName)
                    val localFile = app.isoDownloader.getLocalFile(entry.fileName)
                    val downloaded = app.isoDownloader.isDownloaded(entry.fileName) || state is DownloadState.Completed
                    val resumableBytes = if (!downloaded) app.isoDownloader.getResumableBytes(entry.fileName) else 0L

                    ExpressiveGroupRow(index = idx, count = entries.size) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Text(entry.name, style = MaterialTheme.typography.titleSmall)
                                        if (entry.fastTestPick) {
                                            StatusPill(
                                                label = "FAST TEST",
                                                containerColor = Color(0xFFDCFCE7),
                                                contentColor = Color(0xFF166534),
                                            )
                                        }
                                    }
                                    Text(
                                        entry.description,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                                InfoTag(entry.version)
                                InfoTag(entry.sizeLabel)
                                InfoTag(entry.arch)
                            }

                            when (state) {
                                is DownloadState.Downloading -> {
                                    val pct = state.progress
                                    LinearWavyProgressIndicator(
                                        progress = { pct ?: 0.25f },
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                    val mbDone = state.downloadedBytes / (1024f * 1024f)
                                    val mbTotal = if (state.totalBytes > 0L) "%.1f MB".format(state.totalBytes / (1024f * 1024f)) else "?"
                                    val speed = "%.1f MB/s".format(state.bytesPerSec / (1024f * 1024f))
                                    val eta = IsoDownloader.formatEta(state.etaSeconds)
                                    val etaPart = if (eta.isNotBlank()) " · $eta" else ""
                                    val note = if (state.statusNote.isNotBlank()) " · ${state.statusNote}" else ""
                                    Text(
                                        "%.1f / %s · %s · %d stream(s)%s%s".format(mbDone, mbTotal, speed, state.streams, etaPart, note),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                }
                                is DownloadState.Paused -> {
                                    LinearWavyProgressIndicator(progress = { state.progress ?: 0f }, modifier = Modifier.fillMaxWidth())
                                    val mbDone = state.downloadedBytes / (1024f * 1024f)
                                    val mbTotal = if (state.totalBytes > 0L) "%.1f MB".format(state.totalBytes / (1024f * 1024f)) else "?"
                                    Text(
                                        "Paused at %.1f / %s".format(mbDone, mbTotal),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                is DownloadState.Failed -> {
                                    Text("Failed: ${state.message}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                                }
                                else -> if (resumableBytes > 0L) {
                                    Text(
                                        "Partial saved (%.1f MB) — tap Resume".format(resumableBytes / (1024f * 1024f)),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }

                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                when {
                                    downloaded && entry.fileName.endsWith(".apk", ignoreCase = true) -> {
                                        StatusPill(
                                            label = "SAVED IN /ISOS",
                                            containerColor = Color(0xFFDCFCE7),
                                            contentColor = Color(0xFF166534),
                                        )
                                        IconButton(onClick = {
                                            localFile.delete()
                                            Toast.makeText(context, "Removed ${entry.fileName}", Toast.LENGTH_SHORT).show()
                                        }) {
                                            Icon(Icons.Rounded.Delete, "Delete file")
                                        }
                                    }
                                    downloaded -> {
                                        Button(
                                            onClick = {
                                                val vm = VmConfig(
                                                    id = "catalog-${entry.id}",
                                                    name = entry.name,
                                                    preset = entry.recommendedPreset,
                                                    executionMode = VmExecutionMode.LOCAL_BINARY,
                                                    isoDisplayName = entry.fileName,
                                                    isoPathOverride = localFile.absolutePath,
                                                    cloudIsoUrl = entry.directDownloadUrl.orEmpty(),
                                                    ramMb = entry.recommendedRamMb,
                                                    diskSizeGb = entry.recommendedDiskGb,
                                                )
                                                app.vmRepository.upsertVm(vm)
                                                app.processManager.startVm(vm)
                                                onBootInLab()
                                            },
                                        ) {
                                            Icon(Icons.Rounded.PlayArrow, null, modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(4.dp))
                                            Text("Boot in Lab")
                                        }
                                        IconButton(onClick = {
                                            localFile.delete()
                                            Toast.makeText(context, "Removed ${entry.fileName}", Toast.LENGTH_SHORT).show()
                                        }) {
                                            Icon(Icons.Rounded.Delete, "Delete ISO")
                                        }
                                    }
                                    state is DownloadState.Downloading -> {
                                        FilledTonalButton(
                                            onClick = { app.isoDownloader.pauseDownload(state.id) },
                                        ) {
                                            Icon(Icons.Rounded.Pause, null, modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(4.dp))
                                            Text("Pause")
                                        }
                                    }
                                    entry.directDownloadUrl != null -> {
                                        val isApk = entry.fileName.endsWith(".apk", ignoreCase = true)
                                        val label = when {
                                            state is DownloadState.Failed -> "Retry"
                                            state is DownloadState.Paused || resumableBytes > 0L -> "Resume"
                                            isApk -> "Download APK"
                                            else -> "Download ISO"
                                        }
                                        FilledTonalButton(
                                            onClick = {
                                                app.isoDownloader.startDownload(
                                                    id = entry.id,
                                                    url = entry.directDownloadUrl,
                                                    fileName = entry.fileName,
                                                )
                                            },
                                        ) {
                                            Icon(Icons.Rounded.Download, null, modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(4.dp))
                                            Text(label)
                                        }
                                    }
                                }
                                FilledTonalButton(
                                    onClick = {
                                        runCatching {
                                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(entry.officialPageUrl)))
                                        }
                                    },
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                ) {
                                    Icon(Icons.Rounded.OpenInBrowser, null, modifier = Modifier.size(15.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Official", fontSize = 12.sp)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
