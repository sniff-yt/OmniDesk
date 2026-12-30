package com.omnidesk.app.display

import android.content.Context
import android.graphics.Bitmap
import android.hardware.display.DisplayManager
import android.os.Handler
import android.os.Looper
import android.util.DisplayMetrics
import android.view.Display
import com.omnidesk.app.qemu.vnc.RfbClient
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class ConnectedDisplayInfo(
    val displayId: Int,
    val name: String,
    val width: Int,
    val height: Int,
    val dpi: Int,
    val refreshRate: Float,
    val isPrimary: Boolean,
)

/**
 * Tracks physical & wireless (Miracast) external displays and projects the REAL booted OS
 * framebuffer (`RealOsPresentation`) onto any connected monitor.
 */
class DisplayController(
    context: Context,
    private val rfbClientProvider: () -> RfbClient?,
) {
    private val appContext = context.applicationContext
    private val displayManager = appContext.getSystemService(Context.DISPLAY_SERVICE) as DisplayManager
    private val mainHandler = Handler(Looper.getMainLooper())
    private var activePresentation: RealOsPresentation? = null

    private val _displays = MutableStateFlow<List<ConnectedDisplayInfo>>(emptyList())
    val displays: StateFlow<List<ConnectedDisplayInfo>> = _displays.asStateFlow()

    private val _projectedDisplayId = MutableStateFlow<Int?>(null)
    val projectedDisplayId: StateFlow<Int?> = _projectedDisplayId.asStateFlow()

    private val listener = object : DisplayManager.DisplayListener {
        override fun onDisplayAdded(displayId: Int) = refreshDisplays()
        override fun onDisplayRemoved(displayId: Int) {
            if (_projectedDisplayId.value == displayId) dismissExternal()
            refreshDisplays()
        }
        override fun onDisplayChanged(displayId: Int) = refreshDisplays()
    }

    init {
        displayManager.registerDisplayListener(listener, mainHandler)
        refreshDisplays()
    }

    fun release() {
        dismissExternal()
        runCatching { displayManager.unregisterDisplayListener(listener) }
    }

    fun refreshDisplays() {
        val list = displayManager.displays.map { d ->
            val metrics = DisplayMetrics()
            @Suppress("DEPRECATION")
            d.getRealMetrics(metrics)
            ConnectedDisplayInfo(
                displayId = d.displayId,
                name = d.name.ifBlank { "Display ${d.displayId}" },
                width = metrics.widthPixels,
                height = metrics.heightPixels,
                dpi = metrics.densityDpi,
                refreshRate = d.refreshRate,
                isPrimary = d.displayId == Display.DEFAULT_DISPLAY,
            )
        }
        _displays.value = list
    }

    fun projectToDisplay(displayId: Int): Boolean {
        val target = displayManager.getDisplay(displayId) ?: return false
        if (target.displayId == Display.DEFAULT_DISPLAY) return false
        dismissExternal()
        return runCatching {
            val presentation = RealOsPresentation(appContext, target, rfbClientProvider)
            presentation.show()
            activePresentation = presentation
            _projectedDisplayId.value = target.displayId
            true
        }.getOrDefault(false)
    }

    fun dismissExternal() {
        runCatching { activePresentation?.dismiss() }
        activePresentation = null
        _projectedDisplayId.value = null
    }

    fun captureExternalBitmap(): Bitmap? = activePresentation?.captureFrameBitmap()
}
