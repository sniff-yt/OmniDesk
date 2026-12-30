package com.omnidesk.app.display

import android.app.Presentation
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Bundle
import android.os.SystemClock
import android.view.Display
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.ComposeView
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
import com.omnidesk.app.desktop.DesktopPreferences
import com.omnidesk.app.desktop.DesktopShell
import com.omnidesk.app.desktop.DesktopWindowController
import com.omnidesk.app.qemu.engine.EmbeddedTerminal
import com.omnidesk.app.qemu.service.VmProcessManager
import com.omnidesk.app.shizuku.ShizukuBridge
import com.omnidesk.app.ui.theme.OmniDeskTheme

/**
 * Custom Lifecycle/SavedState/ViewModelStore owner required so Jetpack Compose works
 * natively inside an Android `Presentation` window on external displays or VirtualDisplays.
 */
private class PresentationComposeOwner : LifecycleOwner, SavedStateRegistryOwner, ViewModelStoreOwner {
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

class DesktopPresentation(
    outerContext: Context,
    display: Display,
    private val preferences: DesktopPreferences,
    private val controller: DesktopWindowController,
    private val terminal: EmbeddedTerminal?,
    private val shizuku: ShizukuBridge?,
    private val processManager: VmProcessManager?,
    private val showCursorOverlay: Boolean = false,
    private val badgeLabelProvider: (() -> String?)? = null,
    private val onDismissRequested: (() -> Unit)? = null,
) : Presentation(outerContext, display) {

    private val owner = PresentationComposeOwner()
    private var composeView: ComposeView? = null
    private var downTimeMs: Long = 0L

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
                val settings by preferences.state.collectAsState()
                OmniDeskTheme(
                    themeMode = settings.themeMode,
                    dynamicColor = settings.dynamicColor,
                ) {
                    DesktopShell(
                        controller = controller,
                        settings = settings,
                        displayId = display.displayId,
                        terminal = terminal,
                        shizuku = shizuku,
                        processManager = processManager,
                        onChangeStyle = { preferences.setStyle(it) },
                        onChangeWallpaper = { preferences.setWallpaper(it) },
                        onExitDesktop = onDismissRequested ?: { dismiss() },
                        showCursorOverlay = showCursorOverlay,
                        cursorLabel = badgeLabelProvider?.invoke(),
                    )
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

    fun dispatchPointerEvent(xPx: Float, yPx: Float, action: Int) {
        val target: View = composeView ?: return
        target.post {
            val now = SystemClock.uptimeMillis()
            if (action == MotionEvent.ACTION_DOWN) {
                downTimeMs = now
            }
            val event = MotionEvent.obtain(
                if (downTimeMs > 0L) downTimeMs else now,
                now,
                action,
                xPx.coerceIn(0f, target.width.toFloat().coerceAtLeast(1f)),
                yPx.coerceIn(0f, target.height.toFloat().coerceAtLeast(1f)),
                0,
            )
            runCatching { target.dispatchTouchEvent(event) }
            event.recycle()
        }
    }

    fun dispatchClick(xPx: Float, yPx: Float) {
        val target: View = composeView ?: return
        target.post {
            val now = SystemClock.uptimeMillis()
            val cx = xPx.coerceIn(0f, target.width.toFloat().coerceAtLeast(1f))
            val cy = yPx.coerceIn(0f, target.height.toFloat().coerceAtLeast(1f))
            val down = MotionEvent.obtain(now, now, MotionEvent.ACTION_DOWN, cx, cy, 0)
            val up = MotionEvent.obtain(now, now + 35L, MotionEvent.ACTION_UP, cx, cy, 0)
            runCatching {
                target.dispatchTouchEvent(down)
                target.dispatchTouchEvent(up)
            }
            down.recycle()
            up.recycle()
        }
    }

    fun captureFrameBitmap(maxWidth: Int = 960): Bitmap? {
        val view = window?.decorView ?: composeView ?: return null
        val vw = view.width
        val vh = view.height
        if (vw <= 0 || vh <= 0) return null
        val scale = (maxWidth.toFloat() / vw.toFloat()).coerceAtMost(1f)
        val bw = (vw * scale).toInt().coerceAtLeast(1)
        val bh = (vh * scale).toInt().coerceAtLeast(1)
        return runCatching {
            val bmp = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bmp)
            canvas.scale(scale, scale)
            view.draw(canvas)
            bmp
        }.getOrNull()
    }
}
