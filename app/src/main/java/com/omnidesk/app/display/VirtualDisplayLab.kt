package com.omnidesk.app.display

import android.content.Context
import android.graphics.Bitmap
import android.graphics.SurfaceTexture
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.os.Handler
import android.os.Looper
import android.view.MotionEvent
import android.view.Surface
import android.view.TextureView
import com.omnidesk.app.desktop.DesktopPreferences
import com.omnidesk.app.desktop.DesktopWindowController
import com.omnidesk.app.qemu.engine.EmbeddedTerminal
import com.omnidesk.app.qemu.service.VmProcessManager
import com.omnidesk.app.shizuku.ShizukuBridge
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class VirtualDisplayStatus(
    val active: Boolean = false,
    val displayId: Int = -1,
    val width: Int = 1280,
    val height: Int = 720,
    val dpi: Int = 160,
    val fps: Int = 0,
    val framesRendered: Long = 0L,
    val errorMessage: String? = null,
)

/**
 * Creates a REAL Android `VirtualDisplay` backed by a live `TextureView` surface and mounts
 * a genuine `DesktopPresentation` onto it in real time (zero mockups or fake frames).
 */
class VirtualDisplayLab(
    private val context: Context,
    private val preferences: DesktopPreferences,
    private val controller: DesktopWindowController,
    private val terminal: EmbeddedTerminal?,
    private val shizuku: ShizukuBridge?,
    private val processManager: VmProcessManager?,
) {
    private val displayManager = context.getSystemService(Context.DISPLAY_SERVICE) as DisplayManager
    private val mainHandler = Handler(Looper.getMainLooper())

    private var virtualDisplay: VirtualDisplay? = null
    private var presentation: DesktopPresentation? = null
    private var outputSurface: Surface? = null
    private var attachedTextureView: TextureView? = null

    private var frameCountWindow = 0
    private var lastFpsTimestampMs = System.currentTimeMillis()
    private var totalFrames = 0L

    private val _status = MutableStateFlow(VirtualDisplayStatus())
    val status: StateFlow<VirtualDisplayStatus> = _status.asStateFlow()

    fun attachTextureView(textureView: TextureView, width: Int, height: Int, dpi: Int) {
        attachedTextureView = textureView
        textureView.surfaceTextureListener = object : TextureView.SurfaceTextureListener {
            override fun onSurfaceTextureAvailable(surfaceTexture: SurfaceTexture, w: Int, h: Int) {
                start(surfaceTexture, width, height, dpi)
            }

            override fun onSurfaceTextureSizeChanged(surfaceTexture: SurfaceTexture, w: Int, h: Int) {
                // Keep configured VirtualDisplay resolution crisp independent of thumbnail view size
            }

            override fun onSurfaceTextureDestroyed(surfaceTexture: SurfaceTexture): Boolean {
                stop()
                return true
            }

            override fun onSurfaceTextureUpdated(surfaceTexture: SurfaceTexture) {
                totalFrames++
                frameCountWindow++
                val now = System.currentTimeMillis()
                val elapsed = now - lastFpsTimestampMs
                if (elapsed >= 1000L) {
                    val fps = ((frameCountWindow * 1000f) / elapsed.toFloat()).toInt()
                    frameCountWindow = 0
                    lastFpsTimestampMs = now
                    _status.value = _status.value.copy(fps = fps, framesRendered = totalFrames)
                }
            }
        }
        if (textureView.isAvailable && textureView.surfaceTexture != null) {
            start(textureView.surfaceTexture!!, width, height, dpi)
        }
    }

    fun reconfigure(width: Int, height: Int, dpi: Int) {
        val tex = attachedTextureView?.surfaceTexture ?: return
        start(tex, width, height, dpi)
    }

    private fun start(surfaceTexture: SurfaceTexture, width: Int, height: Int, dpi: Int) {
        stop()
        val safeW = width.coerceIn(640, 3840)
        val safeH = height.coerceIn(480, 2160)
        val safeDpi = dpi.coerceIn(100, 420)
        runCatching {
            surfaceTexture.setDefaultBufferSize(safeW, safeH)
            val surface = Surface(surfaceTexture)
            outputSurface = surface
            val flags = DisplayManager.VIRTUAL_DISPLAY_FLAG_PRESENTATION or
                DisplayManager.VIRTUAL_DISPLAY_FLAG_OWN_CONTENT_ONLY
            val vd = displayManager.createVirtualDisplay(
                "OmniDesk-TestLab",
                safeW,
                safeH,
                safeDpi,
                surface,
                flags,
            )
            virtualDisplay = vd
            val pres = DesktopPresentation(
                outerContext = context,
                display = vd.display,
                preferences = preferences,
                controller = controller,
                terminal = terminal,
                shizuku = shizuku,
                processManager = processManager,
                showCursorOverlay = true,
                badgeLabelProvider = {
                    val st = _status.value
                    "${st.width}×${st.height} · ${st.dpi}dpi · ${st.fps} FPS · D#${st.displayId}"
                },
            )
            pres.show()
            presentation = pres
            frameCountWindow = 0
            lastFpsTimestampMs = System.currentTimeMillis()
            _status.value = VirtualDisplayStatus(
                active = true,
                displayId = vd.display.displayId,
                width = safeW,
                height = safeH,
                dpi = safeDpi,
                fps = 0,
                framesRendered = totalFrames,
            )
        }.onFailure { err ->
            _status.value = VirtualDisplayStatus(
                active = false,
                width = safeW,
                height = safeH,
                dpi = safeDpi,
                errorMessage = err.message ?: err::class.java.simpleName,
            )
        }
    }

    fun stop() {
        runCatching { presentation?.dismiss() }
        presentation = null
        runCatching { virtualDisplay?.release() }
        virtualDisplay = null
        runCatching { outputSurface?.release() }
        outputSurface = null
        _status.value = _status.value.copy(active = false, displayId = -1, fps = 0)
    }

    fun dispatchTouchNormalized(nx: Float, ny: Float, action: Int) {
        val st = _status.value
        if (!st.active) return
        val x = (nx.coerceIn(0f, 1f) * st.width)
        val y = (ny.coerceIn(0f, 1f) * st.height)
        controller.pointerX = x
        controller.pointerY = y
        mainHandler.post { presentation?.dispatchPointerEvent(x, y, action) }
    }

    fun moveCursorBy(dxPx: Float, dyPx: Float) {
        val st = _status.value
        controller.pointerX = (controller.pointerX + dxPx).coerceIn(0f, st.width.toFloat())
        controller.pointerY = (controller.pointerY + dyPx).coerceIn(0f, st.height.toFloat())
        mainHandler.post {
            presentation?.dispatchPointerEvent(controller.pointerX, controller.pointerY, MotionEvent.ACTION_MOVE)
        }
    }

    fun clickAtCursor() {
        mainHandler.post {
            presentation?.dispatchClick(controller.pointerX, controller.pointerY)
        }
    }

    fun captureBitmap(): Bitmap? {
        val tv = attachedTextureView
        if (tv != null && tv.isAvailable) {
            val bmp = runCatching { tv.getBitmap(960, (960f * _status.value.height / _status.value.width.coerceAtLeast(1)).toInt().coerceAtLeast(240)) }.getOrNull()
            if (bmp != null) return bmp
        }
        return presentation?.captureFrameBitmap()
    }
}
