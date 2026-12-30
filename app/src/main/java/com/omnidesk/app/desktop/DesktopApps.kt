package com.omnidesk.app.desktop

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import android.os.StatFs
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.InsertDriveFile
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Android
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.graphics.drawable.toBitmap
import com.omnidesk.app.qemu.data.VmStatus
import com.omnidesk.app.qemu.engine.EmbeddedTerminal
import com.omnidesk.app.qemu.engine.TerminalShellMode
import com.omnidesk.app.qemu.service.VmProcessManager
import com.omnidesk.app.qemu.vnc.VncState
import com.omnidesk.app.shizuku.ShizukuBridge
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import kotlin.math.roundToInt

@Composable
fun DesktopWindowContent(
    appId: DesktopAppId,
    style: DesktopStyle,
    settings: DesktopSettingsState,
    displayId: Int,
    terminal: EmbeddedTerminal?,
    shizuku: ShizukuBridge?,
    processManager: VmProcessManager?,
    onChangeStyle: (DesktopStyle) -> Unit,
    onChangeWallpaper: (WallpaperPreset) -> Unit,
    onOpenQemuTab: () -> Unit,
) {
    when (appId) {
        DesktopAppId.FILES -> FilesMiniApp(accent = style.accentColor)
        DesktopAppId.TERMINAL -> TerminalMiniApp(terminal = terminal, accent = style.accentColor)
        DesktopAppId.BROWSER -> BrowserMiniApp(accent = style.accentColor)
        DesktopAppId.APP_DRAWER -> InstalledAppsMiniApp(displayId = displayId, shizuku = shizuku, accent = style.accentColor)
        DesktopAppId.SYSTEM_MONITOR -> SystemMonitorMiniApp(displayId = displayId, shizuku = shizuku, processManager = processManager, accent = style.accentColor)
        DesktopAppId.NOTES -> NotesMiniApp(accent = style.accentColor)
        DesktopAppId.CALCULATOR -> CalculatorMiniApp(accent = style.accentColor)
        DesktopAppId.SETTINGS -> DesktopSettingsMiniApp(
            style = style,
            settings = settings,
            onChangeStyle = onChangeStyle,
            onChangeWallpaper = onChangeWallpaper,
        )
        DesktopAppId.QEMU_CONSOLE -> QemuConsoleMiniApp(
            processManager = processManager,
            accent = style.accentColor,
            onOpenQemuTab = onOpenQemuTab,
        )
    }
}

@Composable
private fun FilesMiniApp(accent: Color) {
    val context = LocalContext.current
    val baseDir = remember { context.filesDir }
    var currentDir by remember { mutableStateOf(File(baseDir, "shared").apply { mkdirs() }) }
    var previewText by remember { mutableStateOf<Pair<String, String>?>(null) }
    var refreshTick by remember { mutableIntStateOf(0) }

    val entries = remember(currentDir, refreshTick) {
        currentDir.listFiles()
            ?.sortedWith(compareByDescending<File> { it.isDirectory }.thenBy { it.name.lowercase() })
            ?: emptyList()
    }

    val shortcuts = remember {
        listOf(
            "shared" to File(baseDir, "shared").apply { mkdirs() },
            "isos" to File(baseDir, "isos").apply { mkdirs() },
            "disks" to File(baseDir, "disks").apply { mkdirs() },
            "root" to baseDir,
        )
    }

    Column(modifier = Modifier.fillMaxSize().background(Color(0xFF0F172A))) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color(0xFF1E293B))
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            IconButton(
                onClick = {
                    val parent = currentDir.parentFile
                    if (parent != null && parent.absolutePath.startsWith(baseDir.absolutePath)) {
                        currentDir = parent
                        previewText = null
                    }
                },
                modifier = Modifier.size(26.dp),
            ) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Up", tint = Color.White, modifier = Modifier.size(16.dp))
            }
            shortcuts.forEach { (label, dir) ->
                val selected = currentDir.absolutePath == dir.absolutePath
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = if (selected) accent else Color(0xFF334155),
                    modifier = Modifier.clickable {
                        currentDir = dir
                        previewText = null
                    },
                ) {
                    Text(
                        label,
                        color = Color.White,
                        fontSize = 11.sp,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                    )
                }
            }
            Spacer(Modifier.width(4.dp))
            IconButton(
                onClick = {
                    val folder = File(currentDir, "folder_${System.currentTimeMillis() % 1000}")
                    folder.mkdirs()
                    refreshTick++
                },
                modifier = Modifier.size(26.dp),
            ) {
                Icon(Icons.Rounded.CreateNewFolder, "New folder", tint = Color(0xFFE2E8F0), modifier = Modifier.size(16.dp))
            }
            IconButton(
                onClick = { refreshTick++ },
                modifier = Modifier.size(26.dp),
            ) {
                Icon(Icons.Rounded.Refresh, "Refresh", tint = Color(0xFFE2E8F0), modifier = Modifier.size(16.dp))
            }
        }

        if (previewText != null) {
            val (name, body) = previewText!!
            Column(modifier = Modifier.fillMaxSize().padding(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Text(name, color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 12.sp, modifier = Modifier.weight(1f))
                    Text(
                        "Close",
                        color = accent,
                        fontSize = 11.sp,
                        modifier = Modifier.clickable { previewText = null }.padding(4.dp),
                    )
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    body,
                    color = Color(0xFFCBD5E1),
                    fontFamily = FontFamily.Monospace,
                    fontSize = 11.sp,
                    modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
                )
            }
        } else if (entries.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("Folder is empty (${currentDir.name})", color = Color(0xFF94A3B8), fontSize = 12.sp)
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                items(entries, key = { it.absolutePath }) { file ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color(0xFF1E293B).copy(alpha = 0.7f))
                            .clickable {
                                if (file.isDirectory) {
                                    currentDir = file
                                } else if (file.length() <= 64_000L) {
                                    val text = runCatching { file.readText(Charsets.UTF_8) }.getOrDefault("[Binary file]")
                                    previewText = file.name to text
                                } else {
                                    Toast.makeText(context, "${file.name} (${formatBytes(file.length())})", Toast.LENGTH_SHORT).show()
                                }
                            }
                            .padding(horizontal = 10.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = if (file.isDirectory) Icons.Rounded.Folder else Icons.AutoMirrored.Rounded.InsertDriveFile,
                            contentDescription = null,
                            tint = if (file.isDirectory) Color(0xFFFBBF24) else Color(0xFF94A3B8),
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            file.name,
                            color = Color(0xFFF1F5F9),
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            if (file.isDirectory) "${file.list()?.size ?: 0} items" else formatBytes(file.length()),
                            color = Color(0xFF94A3B8),
                            fontSize = 10.sp,
                        )
                        Spacer(Modifier.width(6.dp))
                        IconButton(
                            onClick = {
                                file.deleteRecursively()
                                refreshTick++
                            },
                            modifier = Modifier.size(22.dp),
                        ) {
                            Icon(Icons.Rounded.Delete, "Delete", tint = Color(0xFF64748B), modifier = Modifier.size(14.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TerminalMiniApp(terminal: EmbeddedTerminal?, accent: Color) {
    if (terminal == null) {
        Box(modifier = Modifier.fillMaxSize().background(Color(0xFF0A0F1A)), contentAlignment = Alignment.Center) {
            Text("Terminal unavailable in preview context", color = Color(0xFF94A3B8), fontSize = 12.sp)
        }
        return
    }
    val lines by terminal.lines.collectAsState()
    val cwd by terminal.cwdLabel.collectAsState()
    val isRunning by terminal.isRunning.collectAsState()
    val mode by terminal.mode.collectAsState()
    var input by remember { mutableStateOf("") }
    val listState = rememberLazyListState()

    LaunchedEffect(lines.size) {
        if (lines.isNotEmpty()) listState.animateScrollToItem(lines.size - 1)
    }

    Column(modifier = Modifier.fillMaxSize().background(Color(0xFF090D16))) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color(0xFF111827))
                .padding(horizontal = 8.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            TerminalShellMode.entries.forEach { m ->
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = if (mode == m) accent else Color(0xFF1F2937),
                    modifier = Modifier.clickable { terminal.setMode(m) },
                ) {
                    Text(m.label, color = Color.White, fontSize = 10.sp, modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp))
                }
            }
            Spacer(Modifier.weight(1f))
            listOf("ls -la", "uname -a", "free -m").forEach { quick ->
                Text(
                    quick,
                    color = Color(0xFF93C5FD),
                    fontSize = 10.sp,
                    fontFamily = FontFamily.Monospace,
                    modifier = Modifier
                        .clip(RoundedCornerShape(4.dp))
                        .background(Color(0xFF1E293B))
                        .clickable { terminal.runCommand(quick) }
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                )
            }
            if (isRunning) {
                IconButton(onClick = { terminal.killActive() }, modifier = Modifier.size(22.dp)) {
                    Icon(Icons.Rounded.Stop, "Stop", tint = Color(0xFFF87171), modifier = Modifier.size(14.dp))
                }
            }
        }

        LazyColumn(
            state = listState,
            modifier = Modifier.weight(1f).fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            items(lines) { line ->
                Text(
                    text = line.text,
                    color = when {
                        line.isError -> Color(0xFFF87171)
                        line.isCommand -> Color(0xFF6EE7B7)
                        else -> Color(0xFFE2E8F0)
                    },
                    fontFamily = FontFamily.Monospace,
                    fontSize = 11.sp,
                    lineHeight = 14.sp,
                )
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color(0xFF111827))
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(cwd, color = Color(0xFF34D399), fontFamily = FontFamily.Monospace, fontSize = 11.sp)
            Spacer(Modifier.width(6.dp))
            BasicTextField(
                value = input,
                onValueChange = { input = it },
                singleLine = true,
                textStyle = TextStyle(color = Color.White, fontFamily = FontFamily.Monospace, fontSize = 11.sp),
                cursorBrush = SolidColor(accent),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = {
                    if (input.isNotBlank()) {
                        terminal.runCommand(input)
                        input = ""
                    }
                }),
                modifier = Modifier.weight(1f),
            )
            Text(
                "RUN",
                color = accent,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier
                    .clickable {
                        if (input.isNotBlank()) {
                            terminal.runCommand(input)
                            input = ""
                        }
                    }
                    .padding(horizontal = 6.dp, vertical = 2.dp),
            )
        }
    }
}

@Composable
private fun BrowserMiniApp(accent: Color) {
    var urlInput by remember { mutableStateOf("https://duckduckgo.com") }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }

    Column(modifier = Modifier.fillMaxSize().background(Color(0xFF0F172A))) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color(0xFF1E293B))
                .padding(horizontal = 6.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            IconButton(onClick = { webViewRef?.goBack() }, modifier = Modifier.size(26.dp)) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back", tint = Color.White, modifier = Modifier.size(16.dp))
            }
            IconButton(onClick = { webViewRef?.goForward() }, modifier = Modifier.size(26.dp)) {
                Icon(Icons.AutoMirrored.Rounded.ArrowForward, "Forward", tint = Color.White, modifier = Modifier.size(16.dp))
            }
            IconButton(onClick = { webViewRef?.reload() }, modifier = Modifier.size(26.dp)) {
                Icon(Icons.Rounded.Refresh, "Reload", tint = Color.White, modifier = Modifier.size(16.dp))
            }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(999.dp))
                    .background(Color(0xFF0F172A))
                    .padding(horizontal = 10.dp, vertical = 5.dp),
            ) {
                BasicTextField(
                    value = urlInput,
                    onValueChange = { urlInput = it },
                    singleLine = true,
                    textStyle = TextStyle(color = Color.White, fontSize = 11.sp),
                    cursorBrush = SolidColor(accent),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                    keyboardActions = KeyboardActions(onGo = {
                        val normalized = if (urlInput.startsWith("http://") || urlInput.startsWith("https://")) urlInput else "https://$urlInput"
                        urlInput = normalized
                        webViewRef?.loadUrl(normalized)
                    }),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            Text(
                "Go",
                color = accent,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier
                    .clickable {
                        val normalized = if (urlInput.startsWith("http://") || urlInput.startsWith("https://")) urlInput else "https://$urlInput"
                        urlInput = normalized
                        webViewRef?.loadUrl(normalized)
                    }
                    .padding(horizontal = 6.dp),
            )
        }

        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                WebView(ctx).apply {
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    webViewClient = object : WebViewClient() {
                        override fun onPageFinished(view: WebView?, url: String?) {
                            if (url != null) urlInput = url
                        }
                    }
                    loadUrl(urlInput)
                    webViewRef = this
                }
            },
        )

        DisposableEffect(Unit) {
            onDispose {
                runCatching { webViewRef?.destroy() }
            }
        }
    }
}

@Composable
private fun InstalledAppsMiniApp(
    displayId: Int,
    shizuku: ShizukuBridge?,
    accent: Color,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var query by remember { mutableStateOf("") }
    var statusText by remember { mutableStateOf("") }
    val apps = remember { loadInstalledApps(context) }
    val filtered = remember(apps, query) {
        if (query.isBlank()) apps else apps.filter {
            it.label.contains(query, ignoreCase = true) || it.packageName.contains(query, ignoreCase = true)
        }
    }

    Column(modifier = Modifier.fillMaxSize().background(Color(0xFF0F172A))) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color(0xFF1E293B))
                .padding(8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(Icons.Rounded.Search, null, tint = Color(0xFF94A3B8), modifier = Modifier.size(16.dp))
            BasicTextField(
                value = query,
                onValueChange = { query = it },
                singleLine = true,
                textStyle = TextStyle(color = Color.White, fontSize = 12.sp),
                cursorBrush = SolidColor(accent),
                modifier = Modifier.weight(1f),
            )
            Surface(shape = RoundedCornerShape(999.dp), color = accent.copy(alpha = 0.25f)) {
                Text(
                    "Display #$displayId",
                    color = Color.White,
                    fontSize = 10.sp,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                )
            }
        }
        if (statusText.isNotBlank()) {
            Text(
                statusText,
                color = Color(0xFFFDE68A),
                fontSize = 10.sp,
                modifier = Modifier.fillMaxWidth().background(Color(0xFF1E293B)).padding(horizontal = 10.dp, vertical = 4.dp),
            )
        }
        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 84.dp),
            contentPadding = PaddingValues(10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            items(filtered, key = { it.packageName }) { app ->
                Column(
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0xFF1E293B).copy(alpha = 0.7f))
                        .clickable {
                            scope.launch {
                                if (shizuku != null && shizuku.status.value.isReady && displayId != 0) {
                                    val (ok, msg) = shizuku.launchAppOnDisplay(app.packageName, app.activityName, displayId, freeform = true)
                                    statusText = msg
                                    if (!ok) Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                                } else {
                                    val intent = context.packageManager.getLaunchIntentForPackage(app.packageName)
                                    if (intent != null) {
                                        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                        runCatching { context.startActivity(intent) }
                                        statusText = if (displayId != 0) {
                                            "Opened normally (enable Shizuku to pin on Display #$displayId freeform)."
                                        } else {
                                            "Launched ${app.label}"
                                        }
                                    }
                                }
                            }
                        }
                        .padding(8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    val bmp = remember(app.packageName) {
                        runCatching { app.icon?.toBitmap(width = 72, height = 72)?.asImageBitmap() }.getOrNull()
                    }
                    if (bmp != null) {
                        Image(bitmap = bmp, contentDescription = app.label, modifier = Modifier.size(34.dp).clip(RoundedCornerShape(8.dp)))
                    } else {
                        Box(
                            modifier = Modifier.size(34.dp).clip(CircleShape).background(accent.copy(alpha = 0.35f)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(Icons.Rounded.Android, null, tint = Color.White, modifier = Modifier.size(18.dp))
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        app.label,
                        color = Color(0xFFF1F5F9),
                        fontSize = 10.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }
    }
}

@Composable
private fun SystemMonitorMiniApp(
    displayId: Int,
    shizuku: ShizukuBridge?,
    processManager: VmProcessManager?,
    accent: Color,
) {
    val context = LocalContext.current
    var usedMemPct by remember { mutableStateOf(0f) }
    var memLabel by remember { mutableStateOf("--") }
    var batteryPct by remember { mutableIntStateOf(0) }
    var charging by remember { mutableStateOf(false) }
    var freeStorageGb by remember { mutableStateOf(0.0) }
    val ramHistory = remember { mutableStateListOf<Float>() }
    val shizukuStatus = shizuku?.status?.collectAsState()?.value
    val vmStatus = processManager?.vmStatus?.collectAsState()?.value

    LaunchedEffect(Unit) {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        while (true) {
            val mi = ActivityManager.MemoryInfo()
            am.getMemoryInfo(mi)
            val used = (mi.totalMem - mi.availMem).coerceAtLeast(0L)
            val pct = if (mi.totalMem > 0L) used.toFloat() / mi.totalMem.toFloat() else 0f
            usedMemPct = pct
            memLabel = "${used / (1024 * 1024)} / ${mi.totalMem / (1024 * 1024)} MB"
            ramHistory.add(pct)
            if (ramHistory.size > 28) ramHistory.removeAt(0)

            val bat = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            if (bat != null) {
                val lvl = bat.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
                val scl = bat.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
                batteryPct = ((lvl * 100f) / scl).roundToInt()
                val status = bat.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
                charging = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL
            }
            runCatching {
                val sf = StatFs(context.filesDir.absolutePath)
                freeStorageGb = (sf.availableBlocksLong * sf.blockSizeLong) / (1024.0 * 1024.0 * 1024.0)
            }
            delay(1500)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF0F172A))
            .verticalScroll(rememberScrollState())
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(Icons.Rounded.Memory, null, tint = accent, modifier = Modifier.size(18.dp))
            Text("${Build.MANUFACTURER} ${Build.MODEL}", color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
        }

        Surface(shape = RoundedCornerShape(12.dp), color = Color(0xFF1E293B)) {
            Column(modifier = Modifier.fillMaxWidth().padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("RAM Usage", color = Color(0xFFCBD5E1), fontSize = 11.sp)
                    Text(memLabel, color = Color.White, fontSize = 11.sp, fontFamily = FontFamily.Monospace)
                }
                LinearProgressIndicator(
                    progress = { usedMemPct },
                    color = accent,
                    trackColor = Color(0xFF334155),
                    modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(999.dp)),
                )
                Canvas(modifier = Modifier.fillMaxWidth().height(48.dp)) {
                    if (ramHistory.size >= 2) {
                        val path = Path()
                        ramHistory.forEachIndexed { i, v ->
                            val x = (i.toFloat() / (ramHistory.size - 1)) * size.width
                            val y = size.height - (v.coerceIn(0f, 1f) * size.height)
                            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                        }
                        drawPath(path, color = accent, style = Stroke(width = 2.5f))
                    }
                }
            }
        }

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StatTile("CPU Cores", "${Runtime.getRuntime().availableProcessors()} threads", Modifier.weight(1f))
            StatTile("Battery", "$batteryPct%${if (charging) " ⚡" else ""}", Modifier.weight(1f))
            StatTile("Free Disk", "%.1f GB".format(freeStorageGb), Modifier.weight(1f))
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StatTile("Display", "ID #$displayId", Modifier.weight(1f))
            StatTile("Shizuku", if (shizukuStatus?.isReady == true) "Ready" else "Optional", Modifier.weight(1f))
            StatTile("QEMU Lab", vmStatus?.name ?: "STOPPED", Modifier.weight(1f))
        }
    }
}

@Composable
private fun StatTile(label: String, value: String, modifier: Modifier = Modifier) {
    Surface(shape = RoundedCornerShape(10.dp), color = Color(0xFF1E293B), modifier = modifier) {
        Column(modifier = Modifier.padding(8.dp)) {
            Text(label, color = Color(0xFF94A3B8), fontSize = 10.sp)
            Text(value, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
        }
    }
}

@Composable
private fun NotesMiniApp(accent: Color) {
    val context = LocalContext.current
    val notesFile = remember { File(context.filesDir, "shared/omnidesk_notes.json").apply { parentFile?.mkdirs() } }
    val notes = remember {
        mutableStateListOf<Pair<String, String>>().apply {
            if (notesFile.exists()) {
                runCatching {
                    val arr = JSONArray(notesFile.readText(Charsets.UTF_8))
                    for (i in 0 until arr.length()) {
                        val obj = arr.getJSONObject(i)
                        add(obj.optString("title") to obj.optString("body"))
                    }
                }
            }
            if (isEmpty()) {
                add("Welcome to OmniDesk" to "Notes save straight to shared/omnidesk_notes.json on your device.")
            }
        }
    }
    var selectedIdx by remember { mutableIntStateOf(0) }

    fun persist() {
        runCatching {
            val arr = JSONArray()
            notes.forEach { (t, b) -> arr.put(JSONObject().put("title", t).put("body", b)) }
            notesFile.writeText(arr.toString(2), Charsets.UTF_8)
        }
    }

    Row(modifier = Modifier.fillMaxSize().background(Color(0xFF0F172A))) {
        Column(
            modifier = Modifier
                .width(120.dp)
                .fillMaxSize()
                .background(Color(0xFF1E293B))
                .padding(6.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("Notes", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                IconButton(
                    onClick = {
                        notes.add("Note ${notes.size + 1}" to "")
                        selectedIdx = notes.lastIndex
                        persist()
                    },
                    modifier = Modifier.size(22.dp),
                ) {
                    Icon(Icons.Rounded.Add, "New", tint = accent, modifier = Modifier.size(16.dp))
                }
            }
            notes.forEachIndexed { idx, (t, _) ->
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = if (idx == selectedIdx) accent.copy(alpha = 0.3f) else Color.Transparent,
                    modifier = Modifier.fillMaxWidth().clickable { selectedIdx = idx },
                ) {
                    Text(
                        t.ifBlank { "Untitled" },
                        color = Color.White,
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(6.dp),
                    )
                }
            }
        }

        if (notes.isNotEmpty() && selectedIdx in notes.indices) {
            val (title, body) = notes[selectedIdx]
            Column(modifier = Modifier.weight(1f).fillMaxSize().padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    BasicTextField(
                        value = title,
                        onValueChange = {
                            notes[selectedIdx] = it to body
                            persist()
                        },
                        singleLine = true,
                        textStyle = TextStyle(color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp),
                        cursorBrush = SolidColor(accent),
                        modifier = Modifier.weight(1f),
                    )
                    if (notes.size > 1) {
                        IconButton(
                            onClick = {
                                notes.removeAt(selectedIdx)
                                selectedIdx = selectedIdx.coerceAtMost(notes.lastIndex).coerceAtLeast(0)
                                persist()
                            },
                            modifier = Modifier.size(24.dp),
                        ) {
                            Icon(Icons.Rounded.Delete, "Delete", tint = Color(0xFF94A3B8), modifier = Modifier.size(15.dp))
                        }
                    }
                }
                Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(Color(0xFF334155)))
                BasicTextField(
                    value = body,
                    onValueChange = {
                        notes[selectedIdx] = title to it
                        persist()
                    },
                    textStyle = TextStyle(color = Color(0xFFE2E8F0), fontSize = 12.sp, lineHeight = 18.sp),
                    cursorBrush = SolidColor(accent),
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
    }
}

@Composable
private fun CalculatorMiniApp(accent: Color) {
    var expr by remember { mutableStateOf("") }
    var display by remember { mutableStateOf("0") }

    val buttons = listOf(
        listOf("C", "(", ")", "÷"),
        listOf("7", "8", "9", "×"),
        listOf("4", "5", "6", "-"),
        listOf("1", "2", "3", "+"),
        listOf("0", ".", "⌫", "="),
    )

    Column(modifier = Modifier.fillMaxSize().background(Color(0xFF0F172A)).padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(Color(0xFF1E293B))
                .padding(10.dp),
            horizontalAlignment = Alignment.End,
        ) {
            Text(expr.ifBlank { " " }, color = Color(0xFF94A3B8), fontSize = 11.sp, maxLines = 1)
            Text(display, color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Bold, maxLines = 1)
        }
        buttons.forEach { row ->
            Row(modifier = Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                row.forEach { key ->
                    val isOp = key in listOf("÷", "×", "-", "+", "=")
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = when {
                            key == "=" -> accent
                            isOp -> accent.copy(alpha = 0.28f)
                            key == "C" -> Color(0xFF7F1D1D)
                            else -> Color(0xFF1E293B)
                        },
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxSize()
                            .clickable {
                                when (key) {
                                    "C" -> {
                                        expr = ""
                                        display = "0"
                                    }
                                    "⌫" -> {
                                        expr = expr.dropLast(1)
                                        display = expr.ifBlank { "0" }
                                    }
                                    "=" -> {
                                        val res = evalSimpleExpression(expr)
                                        display = res
                                        expr = if (res != "Err") res else ""
                                    }
                                    else -> {
                                        expr += key
                                        display = expr
                                    }
                                }
                            },
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(key, color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                        }
                    }
                }
            }
        }
    }
}

private class ExprParser(private val s: String) {
    var pos = 0
    private fun peek() = if (pos < s.length) s[pos] else '\u0000'
    fun parseExpr(): Double {
        var x = parseTerm()
        while (true) {
            when (peek()) {
                '+' -> { pos++; x += parseTerm() }
                '-' -> { pos++; x -= parseTerm() }
                else -> return x
            }
        }
    }
    private fun parseTerm(): Double {
        var x = parseFactor()
        while (true) {
            when (peek()) {
                '*' -> { pos++; x *= parseFactor() }
                '/' -> { pos++; x /= parseFactor() }
                else -> return x
            }
        }
    }
    private fun parseFactor(): Double {
        if (peek() == '+') { pos++; return parseFactor() }
        if (peek() == '-') { pos++; return -parseFactor() }
        if (peek() == '(') {
            pos++
            val v = parseExpr()
            if (peek() == ')') pos++
            return v
        }
        val start = pos
        while (peek().isDigit() || peek() == '.') pos++
        if (start == pos) error("Invalid token")
        return s.substring(start, pos).toDouble()
    }
}

internal fun evalSimpleExpression(raw: String): String {
    val s = raw.replace("×", "*").replace("÷", "/").replace(" ", "")
    if (s.isEmpty()) return "0"
    return runCatching {
        val parser = ExprParser(s)
        val value = parser.parseExpr()
        if (parser.pos != s.length || value.isNaN() || value.isInfinite()) return "Err"
        if (value == value.toLong().toDouble()) value.toLong().toString() else "%.6f".format(value).trimEnd('0').trimEnd('.')
    }.getOrDefault("Err")
}

@Composable
private fun DesktopSettingsMiniApp(
    style: DesktopStyle,
    settings: DesktopSettingsState,
    onChangeStyle: (DesktopStyle) -> Unit,
    onChangeWallpaper: (WallpaperPreset) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF0F172A))
            .verticalScroll(rememberScrollState())
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text("Desktop Style (DeX / Linux Distros)", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
        DesktopStyle.entries.forEach { option ->
            val selected = option == style
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = if (selected) option.accentColor.copy(alpha = 0.25f) else Color(0xFF1E293B),
                modifier = Modifier.fillMaxWidth().clickable { onChangeStyle(option) },
            ) {
                Row(modifier = Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(modifier = Modifier.size(14.dp).clip(CircleShape).background(option.accentColor))
                    Spacer(Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(option.label, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        Text(option.subtitle, color = Color(0xFF94A3B8), fontSize = 10.sp)
                    }
                    if (selected) Text("Active", color = option.accentColor, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
        Spacer(Modifier.height(4.dp))
        Text("Wallpaper", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
        Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            WallpaperPreset.entries.forEach { wp ->
                val selected = wp == settings.wallpaper
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.clickable { onChangeWallpaper(wp) },
                ) {
                    Box(
                        modifier = Modifier
                            .size(width = 64.dp, height = 40.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(androidx.compose.ui.graphics.Brush.linearGradient(wp.colors)),
                    )
                    Text(
                        wp.label.substringBefore(" "),
                        color = if (selected) style.accentColor else Color(0xFF94A3B8),
                        fontSize = 10.sp,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                    )
                }
            }
        }
    }
}

@Composable
private fun QemuConsoleMiniApp(
    processManager: VmProcessManager?,
    accent: Color,
    onOpenQemuTab: () -> Unit,
) {
    if (processManager == null) {
        Box(modifier = Modifier.fillMaxSize().background(Color.Black), contentAlignment = Alignment.Center) {
            Text("QEMU engine not bound", color = Color(0xFF94A3B8), fontSize = 12.sp)
        }
        return
    }
    val vncState by processManager.vncClient.state.collectAsState()
    val vmStatus by processManager.vmStatus.collectAsState()
    val frameVersion by processManager.vncClient.frameVersion.collectAsState()
    val activeVm by processManager.activeVm.collectAsState()

    Box(modifier = Modifier.fillMaxSize().background(Color.Black), contentAlignment = Alignment.Center) {
        if (vncState is VncState.Connected) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                if (frameVersion >= 0L) {
                    processManager.vncClient.withBitmap { bmp ->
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
        } else {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(16.dp)) {
                Text(
                    text = if (vmStatus == VmStatus.RUNNING || vmStatus == VmStatus.STARTING) {
                        "Connecting to ${activeVm?.name ?: "QEMU VM"}…"
                    } else {
                        "No live IsoBox QEMU session running"
                    },
                    color = Color.White,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    "Start Alpine / Debian / Android-x86 or attach a VNC server in Test Lab to view it live inside this desktop window.",
                    color = Color(0xFF94A3B8),
                    fontSize = 11.sp,
                    textAlign = TextAlign.Center,
                )
                Surface(shape = RoundedCornerShape(999.dp), color = accent, modifier = Modifier.clickable(onClick = onOpenQemuTab)) {
                    Row(modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.OpenInNew, null, tint = Color.White, modifier = Modifier.size(14.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Open Test Lab", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}

private fun formatBytes(bytes: Long): String = when {
    bytes >= 1024L * 1024L * 1024L -> "%.1f GB".format(bytes / (1024.0 * 1024.0 * 1024.0))
    bytes >= 1024L * 1024L -> "%.1f MB".format(bytes / (1024.0 * 1024.0))
    bytes >= 1024L -> "${bytes / 1024L} KB"
    else -> "$bytes B"
}
