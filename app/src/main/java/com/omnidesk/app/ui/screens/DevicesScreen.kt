package com.omnidesk.app.ui.screens

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Cast
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.OpenInBrowser
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Smartphone
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.ContainedLoadingIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.omnidesk.app.OmniDeskApp
import com.omnidesk.app.oem.OemCompatibility
import com.omnidesk.app.tv.QrCodeGenerator
import com.omnidesk.app.tv.TvDiscoveryManager
import com.omnidesk.app.ui.components.CodeSnippetBox
import com.omnidesk.app.ui.components.ExpressiveGroupColumn
import com.omnidesk.app.ui.components.ExpressiveGroupRow
import com.omnidesk.app.ui.components.InfoTag
import com.omnidesk.app.ui.components.SectionCard
import com.omnidesk.app.ui.components.StatusPill
import com.omnidesk.app.ui.components.copyToClipboard
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun DevicesScreen(app: OmniDeskApp) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val device = app.detectedDevice
    val currentProfile = device.matchedProfile
    val lanStatus by app.lanServer.status.collectAsState()
    val shizukuStatus by app.shizukuBridge.status.collectAsState()
    val tvScanning by app.tvDiscovery.scanning.collectAsState()
    val discoveredTvs by app.tvDiscovery.devices.collectAsState()
    val tvMessage by app.tvDiscovery.statusMessage.collectAsState()

    var searchQuery by remember { mutableStateOf("") }
    var manualTvIp by remember { mutableStateOf("") }
    var expandedId by remember { mutableStateOf<String?>(currentProfile.id) }
    var expandedTvGuide by remember { mutableStateOf<String?>("GOOGLE_TV") }

    val filteredProfiles = remember(searchQuery) {
        if (searchQuery.isBlank()) OemCompatibility.allProfiles
        else OemCompatibility.allProfiles.filter {
            it.brand.contains(searchQuery, ignoreCase = true) ||
                it.osSkin.contains(searchQuery, ignoreCase = true) ||
                it.nativeDesktopName.contains(searchQuery, ignoreCase = true)
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        // Smart TV Wireless Hub (Google TV, Samsung Tizen, LG webOS, Fire TV, Roku, etc.)
        item {
            SectionCard(
                title = "Wireless TV Connection",
                subtitle = "Google TV, Android TV, Samsung Smart TV (Tizen), LG webOS, Fire TV, Roku, Hisense VIDAA & DLNA TVs",
                trailing = {
                    if (tvScanning) {
                        ContainedLoadingIndicator(modifier = Modifier.size(34.dp))
                    } else {
                        StatusPill(
                            label = if (discoveredTvs.isNotEmpty()) "${discoveredTvs.size} FOUND" else "READY",
                            containerColor = if (discoveredTvs.isNotEmpty()) Color(0xFFDCFCE7) else MaterialTheme.colorScheme.primaryContainer,
                            contentColor = if (discoveredTvs.isNotEmpty()) Color(0xFF166534) else MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                    }
                },
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = { if (tvScanning) app.tvDiscovery.stopScan() else app.tvDiscovery.startScan() },
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(Icons.Rounded.Tv, null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(if (tvScanning) "Stop Scan" else "Scan TVs")
                        }
                        FilledTonalButton(
                            onClick = { TvDiscoveryManager.openSystemWirelessCast(context) },
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(Icons.Rounded.Cast, null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Smart View / Cast", maxLines = 1, fontSize = 12.sp)
                        }
                    }

                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = manualTvIp,
                            onValueChange = { manualTvIp = it },
                            placeholder = { Text("TV IP (e.g. 192.168.1.42)", fontSize = 12.sp) },
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.weight(1f),
                        )
                        FilledTonalButton(
                            onClick = {
                                scope.launch {
                                    val found = app.tvDiscovery.probeManualIp(manualTvIp)
                                    if (found != null) Toast.makeText(context, "Added ${found.name}", Toast.LENGTH_SHORT).show()
                                }
                            },
                        ) { Text("Probe") }
                    }

                    if (tvMessage.isNotBlank()) {
                        Text(tvMessage, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                    }

                    if (discoveredTvs.isNotEmpty()) {
                        ExpressiveGroupColumn {
                            discoveredTvs.forEachIndexed { idx, tv ->
                                ExpressiveGroupRow(
                                    index = idx,
                                    count = discoveredTvs.size,
                                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                ) {
                                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                                            Box(
                                                modifier = Modifier
                                                    .size(12.dp)
                                                    .clip(CircleShape)
                                                    .background(Color(tv.platform.accentHex)),
                                            )
                                            Spacer(Modifier.width(10.dp))
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(tv.name, style = MaterialTheme.typography.titleSmall)
                                                Text(
                                                    "${tv.platform.label} · ${tv.ipAddress} · via ${tv.discoverySource}",
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                )
                                            }
                                        }
                                        Row(
                                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        ) {
                                            if (tv.supportsTizenApi) InfoTag("Tizen API")
                                            if (tv.dialUrl != null) InfoTag("DIAL/Cast")
                                            if (tv.avTransportUrl != null) InfoTag("DLNA")
                                            if (tv.supportsRokuEcp) InfoTag("Roku ECP")
                                            if (tv.supportsAdbPort) InfoTag("ADB:5555")
                                        }
                                        Row(
                                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        ) {
                                            Button(
                                                onClick = {
                                                    if (!lanStatus.running) app.lanServer.start(8080)
                                                    copyToClipboard(context, "TV Receiver URL", app.lanServer.status.value.tvUrl)
                                                    Toast.makeText(context, "Open ${app.lanServer.status.value.tvUrl} on ${tv.name} browser", Toast.LENGTH_LONG).show()
                                                },
                                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                            ) { Text("TV Browser (/tv)", fontSize = 12.sp) }

                                            if (tv.avTransportUrl != null) {
                                                FilledTonalButton(
                                                    onClick = {
                                                        if (!lanStatus.running) app.lanServer.start(8080)
                                                        scope.launch {
                                                            val frameUrl = "${app.lanServer.status.value.url}/frame.jpg"
                                                            val (_, msg) = app.tvDiscovery.sendDlnaFrame(tv, frameUrl)
                                                            Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                                                        }
                                                    },
                                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                                ) { Text("Send Frame", fontSize = 12.sp) }
                                            }

                                            FilledTonalButton(
                                                onClick = { TvDiscoveryManager.openSystemWirelessCast(context) },
                                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                            ) { Text("Cast", fontSize = 12.sp) }

                                            if (tv.supportsAdbPort || tv.platform == com.omnidesk.app.tv.TvPlatform.GOOGLE_TV) {
                                                FilledTonalButton(
                                                    onClick = { copyToClipboard(context, "ADB TV", "adb connect ${tv.ipAddress}:5555") },
                                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                                ) { Text("Copy ADB", fontSize = 12.sp) }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // TV Browser Guides (All Major Smart TV OSes)
                    ExpressiveGroupColumn {
                        TvDiscoveryManager.tvBrandGuides.forEachIndexed { idx, guide ->
                            val isOpen = expandedTvGuide == guide.platform.name
                            ExpressiveGroupRow(
                                index = idx,
                                count = TvDiscoveryManager.tvBrandGuides.size,
                                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                onClick = { expandedTvGuide = if (isOpen) null else guide.platform.name },
                            ) {
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                                        Box(
                                            modifier = Modifier
                                                .size(10.dp)
                                                .clip(CircleShape)
                                                .background(Color(guide.platform.accentHex)),
                                        )
                                        Spacer(Modifier.width(8.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(guide.title, style = MaterialTheme.typography.titleSmall)
                                            Text(
                                                guide.bestOmniDeskMode,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                        Icon(if (isOpen) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, null)
                                    }
                                    AnimatedVisibility(visible = isOpen) {
                                        Column(verticalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.padding(top = 4.dp)) {
                                            Text("Devices: ${guide.examples}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                                            Text("Protocol: ${guide.castMethod}", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium)
                                            guide.steps.forEachIndexed { sIdx, step ->
                                                Text("${sIdx + 1}. $step", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Wireless LAN / Browser Receiver + Scannable TV QR Code
        item {
            SectionCard(
                title = "Wi-Fi TV & Browser Receiver",
                subtitle = "Streams live desktop over Wi-Fi to ANY TV browser (/tv) or PC/tablet (/) — works even on phones without HDMI out.",
                trailing = {
                    StatusPill(
                        label = if (lanStatus.running) "LIVE" else "OFF",
                        containerColor = if (lanStatus.running) Color(0xFFDCFCE7) else MaterialTheme.colorScheme.surfaceContainerHigh,
                        contentColor = if (lanStatus.running) Color(0xFF166534) else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                },
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (lanStatus.running) {
                        val qrBmp = remember(lanStatus.tvUrl) {
                            QrCodeGenerator.generate(lanStatus.tvUrl, sizePx = 320)?.asImageBitmap()
                        }
                        Surface(shape = RoundedCornerShape(18.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                if (qrBmp != null) {
                                    Image(
                                        bitmap = qrBmp,
                                        contentDescription = "QR code for ${lanStatus.tvUrl}",
                                        modifier = Modifier.size(92.dp).clip(RoundedCornerShape(10.dp)).background(Color.White).padding(4.dp),
                                    )
                                }
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text("TV Mode URL", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                                    Text(lanStatus.tvUrl, style = MaterialTheme.typography.titleSmall)
                                    Text("PC: ${lanStatus.url}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Text(
                                        "${lanStatus.connectedViewers} viewer(s) · ${lanStatus.framesSent} frames",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                        IconButton(onClick = { copyToClipboard(context, "TV URL", lanStatus.tvUrl) }, modifier = Modifier.size(32.dp)) {
                                            Icon(Icons.Rounded.ContentCopy, "Copy TV URL", modifier = Modifier.size(18.dp))
                                        }
                                        IconButton(
                                            onClick = {
                                                runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(lanStatus.tvUrl))) }
                                            },
                                            modifier = Modifier.size(32.dp),
                                        ) {
                                            Icon(Icons.Rounded.OpenInBrowser, "Open TV Mode", modifier = Modifier.size(18.dp))
                                        }
                                    }
                                }
                            }
                        }
                        Text(
                            "Tip: Boot Native Linux or Rooted Android PC / QEMU in the Full OS tab to stream the live OS straight to your TV browser.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (lanStatus.running) {
                            FilledTonalButton(onClick = { app.lanServer.stop() }, modifier = Modifier.weight(1f)) {
                                Icon(Icons.Rounded.Stop, null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Stop Server")
                            }
                        } else {
                            Button(onClick = { app.lanServer.start(8080) }, modifier = Modifier.weight(1f)) {
                                Icon(Icons.Rounded.PlayArrow, null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Start TV & Wi-Fi Receiver")
                            }
                        }
                    }
                    if (lanStatus.error != null) {
                        Text(lanStatus.error!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }

        // Current Phone Doctor
        item {
            SectionCard(
                title = "Your Device Doctor",
                subtitle = "${device.marketName} (${device.brand}) · Android ${device.androidVersion} (API ${device.apiLevel})",
                trailing = {
                    StatusPill(
                        label = device.detectedSkin,
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                },
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        InfoTag("DP Alt: ${currentProfile.dpAltMode.label}")
                        InfoTag("ABI: ${device.primaryAbi}")
                    }
                    Text(
                        "Recommended: ${currentProfile.recommendedMode}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        fontWeight = FontWeight.Medium,
                    )
                    Text(
                        "OEM Note: ${currentProfile.shizukuQuirkTitle}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilledTonalButton(
                            onClick = { OemCompatibility.openDeveloperOptions(context) },
                            modifier = Modifier.weight(1f),
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                        ) {
                            Icon(Icons.Rounded.Settings, null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Dev Options", fontSize = 12.sp, maxLines = 1)
                        }
                        FilledTonalButton(
                            onClick = { TvDiscoveryManager.openSystemWirelessCast(context) },
                            modifier = Modifier.weight(1f),
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                        ) {
                            Icon(Icons.Rounded.Cast, null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Cast", fontSize = 12.sp, maxLines = 1)
                        }
                        FilledTonalButton(
                            onClick = { OemCompatibility.openAppDetails(context) },
                            modifier = Modifier.weight(1f),
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                        ) {
                            Icon(Icons.Rounded.Smartphone, null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Battery", fontSize = 12.sp, maxLines = 1)
                        }
                    }
                }
            }
        }

        // Shizuku & ADB Freeform Bridge
        item {
            SectionCard(
                title = "Shizuku & ADB Freeform Engine",
                subtitle = "Optional no-root bridge to launch real installed Android apps in resizable desktop windows.",
                trailing = {
                    IconButton(onClick = { scope.launch { app.shizukuBridge.refreshFlags() } }) {
                        Icon(Icons.Rounded.Refresh, "Refresh")
                    }
                },
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        StatusPill(
                            label = when {
                                shizukuStatus.isReady -> "Connected (UID ${shizukuStatus.uid})"
                                shizukuStatus.binderAlive -> "Running · Needs permission"
                                shizukuStatus.installed -> "Installed · Not started"
                                else -> "Not installed"
                            },
                            containerColor = if (shizukuStatus.isReady) Color(0xFFDCFCE7) else MaterialTheme.colorScheme.surfaceContainerHigh,
                            contentColor = if (shizukuStatus.isReady) Color(0xFF166534) else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        when {
                            shizukuStatus.isReady -> {
                                FilledTonalButton(onClick = { scope.launch { app.shizukuBridge.refreshFlags() } }, modifier = Modifier.weight(1f)) {
                                    Text("Sync Desktop Flags")
                                }
                            }
                            shizukuStatus.binderAlive -> {
                                Button(onClick = { app.shizukuBridge.requestPermission() }, modifier = Modifier.weight(1f)) {
                                    Icon(Icons.Rounded.Security, null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Authorize Shizuku")
                                }
                            }
                            else -> {
                                Button(onClick = { OemCompatibility.openShizukuOrDownload(context) }, modifier = Modifier.weight(1f)) {
                                    Text(if (shizukuStatus.installed) "Open Shizuku" else "Get Shizuku")
                                }
                            }
                        }
                    }

                    ExpressiveGroupColumn {
                        shizukuStatus.flags.forEachIndexed { idx, flag ->
                            ExpressiveGroupRow(
                                index = idx,
                                count = shizukuStatus.flags.size,
                                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(flag.title, style = MaterialTheme.typography.titleSmall)
                                        Text(
                                            flag.description,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    Spacer(Modifier.width(8.dp))
                                    Switch(
                                        checked = flag.isEnabled,
                                        onCheckedChange = { enable ->
                                            if (shizukuStatus.isReady) {
                                                scope.launch { app.shizukuBridge.setGlobalFlag(flag.key, enable) }
                                            } else {
                                                copyToClipboard(context, flag.title, if (enable) flag.adbEnableCommand else flag.adbDisableCommand)
                                                Toast.makeText(context, "Copied ADB command (start Shizuku to toggle directly)", Toast.LENGTH_SHORT).show()
                                            }
                                        },
                                    )
                                }
                            }
                        }
                    }

                    CodeSnippetBox(
                        label = "Enable all via PC / Wireless ADB (no root)",
                        code = shizukuStatus.flags.joinToString("\n") { it.adbEnableCommand },
                    )
                    if (shizukuStatus.lastOutput.isNotBlank()) {
                        Text(shizukuStatus.lastOutput, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                    }
                }
            }
        }

        // All 20 OEM Compatibility Profiles
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Supported Phone Brands (${OemCompatibility.allProfiles.size} OEMs)", style = MaterialTheme.typography.titleLarge)
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text("Search Samsung, Redmi, Vivo, Oppo, Motorola…") },
                    leadingIcon = { Icon(Icons.Rounded.Search, null) },
                    singleLine = true,
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }

        item {
            ExpressiveGroupColumn {
                filteredProfiles.forEachIndexed { idx, profile ->
                    val expanded = expandedId == profile.id
                    val isMine = profile.id == currentProfile.id
                    ExpressiveGroupRow(
                        index = idx,
                        count = filteredProfiles.size,
                        onClick = { expandedId = if (expanded) null else profile.id },
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                                Box(
                                    modifier = Modifier
                                        .size(12.dp)
                                        .clip(CircleShape)
                                        .background(Color(profile.accentHex)),
                                )
                                Spacer(Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Text(profile.brand, style = MaterialTheme.typography.titleSmall)
                                        if (isMine) {
                                            StatusPill(
                                                label = "YOUR PHONE",
                                                containerColor = MaterialTheme.colorScheme.primaryContainer,
                                                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                            )
                                        }
                                    }
                                    Text(
                                        "${profile.osSkin} · ${profile.dpAltMode.label}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                Icon(if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, null)
                            }
                            AnimatedVisibility(visible = expanded) {
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 4.dp)) {
                                    Text("Native: ${profile.nativeDesktopName}", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
                                    Text("Wireless: ${profile.wirelessCastSupport}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Text("Quirk: ${profile.shizukuQuirkTitle}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                                    profile.setupSteps.forEachIndexed { sIdx, step ->
                                        Text("${sIdx + 1}. $step", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
