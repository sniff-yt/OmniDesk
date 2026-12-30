package com.omnidesk.app.desktop

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import android.os.StatFs
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowForward
import androidx.compose.material.icons.rounded.DesktopWindows
import androidx.compose.material.icons.rounded.DeveloperBoard
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ContainedLoadingIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.omnidesk.app.OmniDeskApp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

enum class OsBootStage {
    BOOTING,
    LOCK_SCREEN,
    DESKTOP,
}

/**
 * Real hardware-init boot sequence and lock screen displayed before entering OmniDesk's
 * full-screen desktop shell. Every log line reflects live Android/PRoot/Display probes.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun OsBootScreen(
    app: OmniDeskApp,
    style: DesktopStyle,
    onBootComplete: () -> Unit,
    onOpenLinuxMode: () -> Unit,
) {
    val context = LocalContext.current
    var stage by remember { mutableStateOf(OsBootStage.BOOTING) }
    var progress by remember { mutableFloatStateOf(0.05f) }
    var verboseLog by remember { mutableStateOf(false) }
    val bootLines = remember { mutableStateListOf<Pair<String, String>>() }

    LaunchedEffect(Unit) {
        if (stage != OsBootStage.BOOTING) return@LaunchedEffect
        val probes: List<Pair<String, suspend () -> String>> = listOf(
            "cpu" to {
                val cores = Runtime.getRuntime().availableProcessors()
                val abi = Build.SUPPORTED_ABIS?.firstOrNull() ?: "unknown"
                "Detected $cores CPU thread(s), arch=$abi (${Build.MODEL})"
            },
            "mem" to {
                val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
                val mi = ActivityManager.MemoryInfo()
                am.getMemoryInfo(mi)
                val sf = StatFs(context.filesDir.absolutePath)
                val freeGb = (sf.availableBlocksLong * sf.blockSizeLong) / (1024.0 * 1024.0 * 1024.0)
                "RAM ${mi.availMem / (1024 * 1024)}/${mi.totalMem / (1024 * 1024)} MB free · disk %.1f GB".format(freeGb)
            },
            "fs" to {
                val dirs = listOf("shared", "isos", "disks").map { File(context.filesDir, it).apply { mkdirs() }.name }
                "Mounted workspace volumes: /${dirs.joinToString(", /")}"
            },
            "alpine" to {
                val st = withContext(Dispatchers.IO) { app.alpineManager.getStatus() }
                "Alpine ${st.version} (${st.arch}) · QEMU=${if (st.qemuInstalledInAlpine) "ready" else "bundled"}"
            },
            "display" to {
                withContext(Dispatchers.Main) { app.displayController.refreshDisplays() }
                val count = app.displayController.displays.value.size
                "DisplayManager online · $count display output(s) detected"
            },
            "shizuku" to {
                val st = app.shizukuBridge.status.value
                "Shizuku binder=${if (st.isReady) "authorized (UID ${st.uid})" else if (st.binderAlive) "alive (needs permission)" else "inactive (optional)"}"
            },
            "apps" to {
                val count = withContext(Dispatchers.IO) { loadInstalledApps(context).size }
                "Indexed $count launchable Android applications"
            },
        )

        probes.forEachIndexed { idx, (tag, probe) ->
            val msg = withContext(Dispatchers.IO) { runCatching { probe() }.getOrDefault("$tag check skipped") }
            bootLines.add(tag to msg)
            progress = (idx + 1).toFloat() / probes.size.toFloat()
            delay(175)
        }
        delay(320)
        stage = OsBootStage.LOCK_SCREEN
    }

    when (stage) {
        OsBootStage.BOOTING -> {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0xFF04060A))
                    .padding(28.dp),
            ) {
                if (verboseLog) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            "OmniDesk OS Bootloader · ${style.label} · Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})",
                            color = Color(0xFF94A3B8),
                            fontFamily = FontFamily.Monospace,
                            fontSize = 12.sp,
                        )
                        Spacer(Modifier.height(6.dp))
                        bootLines.forEach { (tag, msg) ->
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("[  OK  ]", color = Color(0xFF4ADE80), fontFamily = FontFamily.Monospace, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                Text("($tag) $msg", color = Color(0xFFE2E8F0), fontFamily = FontFamily.Monospace, fontSize = 12.sp)
                            }
                        }
                    }
                } else {
                    Column(
                        modifier = Modifier.align(Alignment.Center),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(18.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(78.dp)
                                .clip(RoundedCornerShape(24.dp))
                                .background(style.accentColor.copy(alpha = 0.22f)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(Icons.Rounded.DesktopWindows, null, tint = style.accentColor, modifier = Modifier.size(40.dp))
                        }
                        Text(
                            text = "${style.label} OS",
                            color = Color.White,
                            fontSize = 28.sp,
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = (-0.5).sp,
                        )
                        ContainedLoadingIndicator(modifier = Modifier.size(44.dp))
                        LinearWavyProgressIndicator(
                            progress = { progress },
                            modifier = Modifier.width(240.dp),
                            color = style.accentColor,
                        )
                        Text(
                            text = bootLines.lastOrNull()?.second ?: "Initializing hardware probes…",
                            color = Color(0xFF94A3B8),
                            fontFamily = FontFamily.Monospace,
                            fontSize = 11.sp,
                        )
                    }
                }

                Row(
                    modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = Color(0xFF1E293B),
                        modifier = Modifier.clickable { verboseLog = !verboseLog },
                    ) {
                        Row(modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.Terminal, null, tint = Color(0xFF6EE7B7), modifier = Modifier.size(14.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(if (verboseLog) "Splash View" else "Verbose Boot Log", color = Color.White, fontSize = 11.sp)
                        }
                    }
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = Color(0xFF1E293B),
                        modifier = Modifier.clickable { onBootComplete() },
                    ) {
                        Text("Skip Boot", color = Color(0xFFCBD5E1), fontSize = 11.sp, modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp))
                    }
                }
            }
        }

        OsBootStage.LOCK_SCREEN -> {
            val timeStr = remember { mutableStateOf("") }
            val dateStr = remember { mutableStateOf("") }
            var batteryPct by remember { mutableIntStateOf(100) }
            LaunchedEffect(Unit) {
                val tf = SimpleDateFormat("HH:mm", Locale.getDefault())
                val df = SimpleDateFormat("EEEE, MMMM d", Locale.getDefault())
                while (true) {
                    val now = Date()
                    timeStr.value = tf.format(now)
                    dateStr.value = df.format(now)
                    val bat = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
                    if (bat != null) {
                        val lvl = bat.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
                        val scl = bat.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
                        batteryPct = ((lvl * 100f) / scl).roundToInt()
                    }
                    delay(5000)
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Brush.linearGradient(style.defaultWallpaper.colors))
                    .padding(28.dp),
            ) {
                Column(
                    modifier = Modifier.align(Alignment.TopCenter).padding(top = 12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(timeStr.value, color = Color.White, fontSize = 56.sp, fontWeight = FontWeight.Light, letterSpacing = (-1).sp)
                    Text(dateStr.value, color = Color.White.copy(alpha = 0.85f), fontSize = 15.sp)
                }

                Column(
                    modifier = Modifier.align(Alignment.Center).padding(top = 56.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(68.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.18f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(Icons.Rounded.Person, null, tint = Color.White, modifier = Modifier.size(38.dp))
                    }
                    Text("${app.detectedDevice.brand} · ${app.detectedDevice.model}", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                    Text("${style.label} · Battery $batteryPct%", color = Color.White.copy(alpha = 0.78f), fontSize = 12.sp)
                    Spacer(Modifier.height(4.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(
                            onClick = onBootComplete,
                            shape = RoundedCornerShape(999.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = style.accentColor, contentColor = Color.White),
                        ) {
                            Icon(Icons.Rounded.LockOpen, null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Sign In to Desktop")
                        }
                        FilledTonalButton(
                            onClick = onOpenLinuxMode,
                            shape = RoundedCornerShape(999.dp),
                        ) {
                            Icon(Icons.Rounded.DeveloperBoard, null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Boot Full Linux / QEMU")
                        }
                    }
                }
            }
        }

        OsBootStage.DESKTOP -> onBootComplete()
    }
}
