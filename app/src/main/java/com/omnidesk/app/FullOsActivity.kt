package com.omnidesk.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Keyboard
import androidx.compose.material.icons.rounded.Mouse
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material3.ContainedLoadingIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.omnidesk.app.qemu.vnc.VncState
import com.omnidesk.app.qemu.vnc.X11Keysyms
import com.omnidesk.app.ui.theme.OmniDeskTheme
import kotlin.math.roundToInt

/**
 * Full-screen landscape viewer for a REAL booted OS session (either Native Alpine ARM64
 * XFCE4/Openbox/LXQt/MATE via Xvnc, or IsoBox QEMU 9.1.2 booting Rooted Android-x86/Bliss OS/TinyCore/CorePlus/etc.).
 */
class FullOsActivity : ComponentActivity() {
    @OptIn(ExperimentalMaterial3ExpressiveApi::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val insets = WindowCompat.getInsetsController(window, window.decorView)
        insets.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        insets.hide(WindowInsetsCompat.Type.systemBars())

        val app = application as OmniDeskApp
        val source = intent.getStringExtra("source") ?: "linux" // "linux" or "qemu"
        val client = if (source == "qemu") app.processManager.vncClient else app.nativeLinux.vncClient

        setContent {
            val settings by app.preferences.state.collectAsState()
            val vncState by client.state.collectAsState()
            val frameVersion by client.frameVersion.collectAsState()
            val linuxLogs by app.nativeLinux.logs.collectAsState()
            val qemuLogs by app.processManager.logs.collectAsState()

            var trackpadMode by remember { mutableStateOf(false) }
            var showKeyboard by remember { mutableStateOf(false) }
            var textInput by remember { mutableStateOf("") }
            var cursorX by remember { mutableFloatStateOf(400f) }
            var cursorY by remember { mutableFloatStateOf(300f) }

            OmniDeskTheme(themeMode = settings.themeMode, dynamicColor = settings.dynamicColor) {
                Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
                    when (vncState) {
                        is VncState.Connected -> {
                            Canvas(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .pointerInput(trackpadMode) {
                                        detectDragGestures { change, drag ->
                                            change.consume()
                                            val fbW = client.currentWidth.toFloat().coerceAtLeast(1f)
                                            val fbH = client.currentHeight.toFloat().coerceAtLeast(1f)
                                            if (trackpadMode) {
                                                cursorX = (cursorX + drag.x * settings.cursorSpeed).coerceIn(0f, fbW - 1f)
                                                cursorY = (cursorY + drag.y * settings.cursorSpeed).coerceIn(0f, fbH - 1f)
                                                client.sendPointer(cursorX.roundToInt(), cursorY.roundToInt(), 0)
                                            }
                                        }
                                    }
                                    .pointerInput(trackpadMode) {
                                        detectTapGestures(
                                            onTap = { tap ->
                                                val fbW = client.currentWidth.toFloat().coerceAtLeast(1f)
                                                val fbH = client.currentHeight.toFloat().coerceAtLeast(1f)
                                                val fit = minOf(size.width / fbW, size.height / fbH)
                                                if (!trackpadMode) {
                                                    cursorX = ((tap.x - (size.width - fbW * fit) / 2f) / fit).coerceIn(0f, fbW - 1f)
                                                    cursorY = ((tap.y - (size.height - fbH * fit) / 2f) / fit).coerceIn(0f, fbH - 1f)
                                                }
                                                client.sendClick(cursorX.roundToInt(), cursorY.roundToInt(), 1)
                                            },
                                            onLongPress = { tap ->
                                                val fbW = client.currentWidth.toFloat().coerceAtLeast(1f)
                                                val fbH = client.currentHeight.toFloat().coerceAtLeast(1f)
                                                val fit = minOf(size.width / fbW, size.height / fbH)
                                                if (!trackpadMode) {
                                                    cursorX = ((tap.x - (size.width - fbW * fit) / 2f) / fit).coerceIn(0f, fbW - 1f)
                                                    cursorY = ((tap.y - (size.height - fbH * fit) / 2f) / fit).coerceIn(0f, fbH - 1f)
                                                }
                                                client.sendRightClick(cursorX.roundToInt(), cursorY.roundToInt())
                                            },
                                        )
                                    },
                            ) {
                                if (frameVersion >= 0L) {
                                    client.withBitmap { bmp ->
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
                        else -> {
                            // Real live boot console log while kernel / Xvnc initializes
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(24.dp)
                                    .verticalScroll(rememberScrollState()),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    ContainedLoadingIndicator(modifier = Modifier.size(36.dp))
                                    Text(
                                        if (source == "qemu") "Booting QEMU Full OS…" else "Booting Native Linux OS…",
                                        color = Color.White,
                                        fontSize = 18.sp,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                }
                                Spacer(Modifier.height(8.dp))
                                val lines = if (source == "qemu") qemuLogs.map { "[${it.tag}] ${it.message}" } else linuxLogs
                                lines.takeLast(28).forEach { line ->
                                    Text(line, color = Color(0xFF4ADE80), fontFamily = FontFamily.Monospace, fontSize = 11.sp)
                                }
                                if (lines.isEmpty()) {
                                    Text(
                                        "Waiting for display pipe… Start Native Linux or a QEMU VM from Test Lab.",
                                        color = Color(0xFF94A3B8),
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 12.sp,
                                    )
                                }
                            }
                        }
                    }

                    // Floating translucent OS toolbar
                    Column(
                        modifier = Modifier.align(Alignment.BottomCenter).padding(10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        if (showKeyboard) {
                            Surface(shape = RoundedCornerShape(16.dp), color = Color(0xE0111827)) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    OutlinedTextField(
                                        value = textInput,
                                        onValueChange = { textInput = it },
                                        placeholder = { Text("Type command or text…", fontSize = 12.sp) },
                                        singleLine = true,
                                        modifier = Modifier.width(260.dp),
                                    )
                                    FilledTonalButton(onClick = {
                                        client.sendText(textInput)
                                        client.sendKeyTap(X11Keysyms.RETURN)
                                        textInput = ""
                                    }) { Text("Send") }
                                }
                            }
                        }

                        Surface(shape = RoundedCornerShape(999.dp), color = Color(0xCC0F172A)) {
                            Row(
                                modifier = Modifier
                                    .horizontalScroll(rememberScrollState())
                                    .padding(horizontal = 10.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                IconButton(onClick = { trackpadMode = !trackpadMode }, modifier = Modifier.size(34.dp)) {
                                    Icon(if (trackpadMode) Icons.Rounded.Mouse else Icons.Rounded.TouchApp, "Pointer", tint = Color.White, modifier = Modifier.size(18.dp))
                                }
                                IconButton(onClick = { showKeyboard = !showKeyboard }, modifier = Modifier.size(34.dp)) {
                                    Icon(Icons.Rounded.Keyboard, "Keyboard", tint = Color.White, modifier = Modifier.size(18.dp))
                                }
                                listOf("Esc" to X11Keysyms.ESCAPE, "Tab" to X11Keysyms.TAB, "Super" to X11Keysyms.SUPER_L, "Enter" to X11Keysyms.RETURN).forEach { (lbl, ks) ->
                                    Text(
                                        lbl,
                                        color = Color(0xFFE2E8F0),
                                        fontSize = 11.sp,
                                        modifier = Modifier
                                            .clickable { client.sendKeyTap(ks) }
                                            .padding(horizontal = 8.dp, vertical = 6.dp),
                                    )
                                }
                                IconButton(
                                    onClick = { client.sendKeyCombo(X11Keysyms.CONTROL_L, X11Keysyms.ALT_L, X11Keysyms.DELETE) },
                                    modifier = Modifier.size(34.dp),
                                ) {
                                    Icon(Icons.Rounded.RestartAlt, "Ctrl+Alt+Del", tint = Color(0xFFFDE68A), modifier = Modifier.size(18.dp))
                                }
                                IconButton(onClick = { finish() }, modifier = Modifier.size(34.dp)) {
                                    Icon(Icons.Rounded.Close, "Exit", tint = Color(0xFFFCA5A5), modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
