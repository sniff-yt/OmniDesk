package com.omnidesk.app.display

import android.app.Presentation
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Bundle
import android.view.Display
import android.view.ViewGroup
import android.view.WindowManager
import androidx.compose.foundation.Canvas as ComposeCanvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.omnidesk.app.qemu.vnc.RfbClient
import com.omnidesk.app.qemu.vnc.VncState
import kotlin.math.roundToInt

private class RealOsPresentationOwner : LifecycleOwner, SavedStateRegistryOwner, ViewModelStoreOwner {
    private val lifecycleRegistry = LifecycleRegistry(this)
    private val savedStateController = SavedStateRegistryController.create(this)
    private val store = ViewModelStore()

    override val lifecycle: Lifecycle get() = lifecycleRegistry
    override val savedStateRegistry: SavedStateRegistry get() = savedStateController.savedStateRegistry
    override val viewModelStore: ViewModelStore get() = store

    fun onCreate() {
        savedStateController.performRestore(null)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_CREATE)
    }

    fun onStart() {
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_START)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
    }

    fun onStop() {
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_PAUSE)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_STOP)
    }

    fun onDestroy() {
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_DESTROY)
        store.clear()
    }
}

/**
 * Projects the REAL booted OS framebuffer (Native ARM64 Linux or QEMU Android-x86 / TinyCore / etc.)
 * directly onto an external HDMI / DisplayPort / Miracast monitor. Zero fake desktop UI.
 */
class RealOsPresentation(
    outerContext: Context,
    display: Display,
    private val rfbClientProvider: () -> RfbClient?,
) : Presentation(outerContext, display) {

    private val owner = RealOsPresentationOwner()
    private var composeView: ComposeView? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window?.addFlags(WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED)
        window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        owner.onCreate()

        val root = ComposeView(context).apply {
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            )
            setViewTreeLifecycleOwner(owner)
            setViewTreeSavedStateRegistryOwner(owner)
            setViewTreeViewModelStoreOwner(owner)
            setContent {
                val client = rfbClientProvider()
                Box(modifier = Modifier.fillMaxSize().background(Color.Black), contentAlignment = Alignment.Center) {
                    if (client != null) {
                        val vncState by client.state.collectAsState()
                        val frameVersion by client.frameVersion.collectAsState()
                        if (vncState is VncState.Connected) {
                            ComposeCanvas(modifier = Modifier.fillMaxSize()) {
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
                        } else {
                            StandbyOverlay(display.displayId)
                        }
                    } else {
                        StandbyOverlay(display.displayId)
                    }
                }
            }
        }
        composeView = root
        window?.decorView?.let { decor ->
            decor.setViewTreeLifecycleOwner(owner)
            decor.setViewTreeSavedStateRegistryOwner(owner)
            decor.setViewTreeViewModelStoreOwner(owner)
        }
        setContentView(root)
    }

    override fun onStart() {
        super.onStart()
        owner.onStart()
    }

    override fun onStop() {
        owner.onStop()
        super.onStop()
    }

    override fun dismiss() {
        runCatching { owner.onDestroy() }
        super.dismiss()
    }

    fun captureFrameBitmap(maxWidth: Int = 960): Bitmap? {
        val view = window?.decorView ?: composeView ?: return null
        val vw = view.width
        val vh = view.height
        if (vw <= 0 || vh <= 0) return null
        val scale = (maxWidth.toFloat() / vw.toFloat()).coerceAtMost(1f)
        return runCatching {
            val bmp = Bitmap.createBitmap((vw * scale).toInt().coerceAtLeast(1), (vh * scale).toInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bmp)
            canvas.scale(scale, scale)
            view.draw(canvas)
            bmp
        }.getOrNull()
    }
}

@androidx.compose.runtime.Composable
private fun StandbyOverlay(displayId: Int) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.padding(24.dp),
    ) {
        Text("OmniDesk · Display #$displayId Connected", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
        Text(
            "Boot Native Linux (XFCE4 / Openbox / LXQt / MATE) or a QEMU OS (Rooted Android-x86 / TinyCore) on your phone to project it here.",
            color = Color(0xFF94A3B8),
            fontFamily = FontFamily.Monospace,
            fontSize = 13.sp,
        )
    }
}
