package com.omnidesk.app.desktop

import android.content.Context
import android.content.Intent
import android.graphics.drawable.Drawable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class DesktopStyle(
    val label: String,
    val subtitle: String,
    val accentColor: Color,
    val panelColor: Color,
    val panelContentColor: Color,
    val windowChromeColor: Color,
    val isDarkChrome: Boolean,
    val defaultWallpaper: WallpaperPreset,
) {
    ONE_DEX(
        label = "One DeX",
        subtitle = "Samsung DeX taskbar & status pill",
        accentColor = Color(0xFF3B82F6),
        panelColor = Color(0xE60F172A),
        panelContentColor = Color(0xFFF8FAFC),
        windowChromeColor = Color(0xFF1E293B),
        isDarkChrome = true,
        defaultWallpaper = WallpaperPreset.ONE_UI_OCEAN,
    ),
    UBUNTU_GNOME(
        label = "Ubuntu",
        subtitle = "GNOME top bar & left vertical dock",
        accentColor = Color(0xFFE95420),
        panelColor = Color(0xE82C001E),
        panelContentColor = Color(0xFFFFFFFF),
        windowChromeColor = Color(0xFF2D2D2D),
        isDarkChrome = true,
        defaultWallpaper = WallpaperPreset.UBUNTU_SUNSET,
    ),
    KDE_PLASMA(
        label = "KDE Plasma",
        subtitle = "Breeze bottom panel & Kickoff menu",
        accentColor = Color(0xFF3DAEE9),
        panelColor = Color(0xE81B1E20),
        panelContentColor = Color(0xFFEFF0F1),
        windowChromeColor = Color(0xFF232629),
        isDarkChrome = true,
        defaultWallpaper = WallpaperPreset.BREEZE_COBALT,
    ),
    PIXEL_DESK(
        label = "Pixel Desk",
        subtitle = "Android 16 floating pill shelf",
        accentColor = Color(0xFF6750A4),
        panelColor = Color(0xEE1F1D2B),
        panelContentColor = Color(0xFFF5EFF7),
        windowChromeColor = Color(0xFF2B2930),
        isDarkChrome = true,
        defaultWallpaper = WallpaperPreset.EXPRESSIVE_NEBULA,
    ),
    ELEMENTARY_OS(
        label = "Elementary",
        subtitle = "Top menu bar & floating bottom dock",
        accentColor = Color(0xFF3689E6),
        panelColor = Color(0xD8111827),
        panelContentColor = Color(0xFFF9FAFB),
        windowChromeColor = Color(0xFF1F2937),
        isDarkChrome = true,
        defaultWallpaper = WallpaperPreset.EMERALD_AURORA,
    ),
}

enum class WallpaperPreset(
    val label: String,
    val colors: List<Color>,
) {
    ONE_UI_OCEAN(
        label = "One UI Ocean",
        colors = listOf(Color(0xFF0A192F), Color(0xFF112D60), Color(0xFF0E7490), Color(0xFF1E3A8A)),
    ),
    UBUNTU_SUNSET(
        label = "Ubuntu Sunset",
        colors = listOf(Color(0xFF2C001E), Color(0xFF77216F), Color(0xFFC73E3A), Color(0xFFE95420)),
    ),
    BREEZE_COBALT(
        label = "Breeze Cobalt",
        colors = listOf(Color(0xFF0F172A), Color(0xFF1D4ED8), Color(0xFF0284C7), Color(0xFF0D9488)),
    ),
    EXPRESSIVE_NEBULA(
        label = "Expressive Nebula",
        colors = listOf(Color(0xFF1E1B4B), Color(0xFF4C1D95), Color(0xFF7E22CE), Color(0xFF0F766E)),
    ),
    EMERALD_AURORA(
        label = "Emerald Aurora",
        colors = listOf(Color(0xFF064E3B), Color(0xFF047857), Color(0xFF0F766E), Color(0xFF1E293B)),
    ),
    GRAPHITE_PRO(
        label = "Graphite Pro",
        colors = listOf(Color(0xFF09090B), Color(0xFF18181B), Color(0xFF27272A), Color(0xFF3F3F46)),
    ),
}

enum class DesktopAppId(
    val title: String,
    val shortLabel: String,
    val defaultWidthDp: Float,
    val defaultHeightDp: Float,
    val badgeColor: Color,
) {
    FILES("Files", "Files", 500f, 340f, Color(0xFFF59E0B)),
    TERMINAL("Terminal", "Term", 520f, 330f, Color(0xFF10B981)),
    BROWSER("Web Browser", "Web", 560f, 370f, Color(0xFF3B82F6)),
    APP_DRAWER("Android Apps", "Apps", 490f, 340f, Color(0xFF8B5CF6)),
    SYSTEM_MONITOR("System Monitor", "Stats", 460f, 330f, Color(0xFF06B6D4)),
    NOTES("Notes", "Notes", 380f, 300f, Color(0xFFEAB308)),
    CALCULATOR("Calculator", "Calc", 300f, 370f, Color(0xFFEC4899)),
    SETTINGS("Desktop Settings", "Settings", 460f, 340f, Color(0xFF64748B)),
    QEMU_CONSOLE("IsoBox QEMU Live", "QEMU", 560f, 380f, Color(0xFFEA580C)),
}

enum class WindowSnapMode {
    NONE,
    MAXIMIZED,
    LEFT_HALF,
    RIGHT_HALF,
}

data class DesktopWindow(
    val id: String,
    val appId: DesktopAppId,
    val title: String,
    val xDp: Float,
    val yDp: Float,
    val widthDp: Float,
    val heightDp: Float,
    val zIndex: Int,
    val minimized: Boolean = false,
    val snapMode: WindowSnapMode = WindowSnapMode.NONE,
)

data class InstalledAppEntry(
    val label: String,
    val packageName: String,
    val activityName: String,
    val icon: Drawable? = null,
)

fun loadInstalledApps(context: Context): List<InstalledAppEntry> {
    return runCatching {
        val pm = context.packageManager
        val intent = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
        }
        pm.queryIntentActivities(intent, 0)
            .mapNotNull { info ->
                val act = info.activityInfo ?: return@mapNotNull null
                if (act.packageName == context.packageName) return@mapNotNull null
                InstalledAppEntry(
                    label = info.loadLabel(pm).toString().ifBlank { act.packageName },
                    packageName = act.packageName,
                    activityName = act.name,
                    icon = runCatching { info.loadIcon(pm) }.getOrNull(),
                )
            }
            .distinctBy { it.packageName }
            .sortedBy { it.label.lowercase() }
    }.getOrDefault(emptyList())
}

/**
 * Manages live desktop windows inside any host (External Presentation, On-Device DesktopActivity,
 * or Test Lab VirtualDisplay).
 */
class DesktopWindowController {
    val windows = mutableStateListOf<DesktopWindow>()
    var activeWindowId by mutableStateOf<String?>(null)
        private set
    private var nextZ by mutableIntStateOf(1)
    private var openSeq by mutableIntStateOf(0)

    var startMenuOpen by mutableStateOf(false)
    var quickSettingsOpen by mutableStateOf(false)
    var pointerX by mutableStateOf(320f)
    var pointerY by mutableStateOf(200f)

    init {
        openApp(DesktopAppId.SYSTEM_MONITOR, customOffset = 32f to 28f)
        openApp(DesktopAppId.TERMINAL, customOffset = 200f to 72f)
    }

    fun openApp(appId: DesktopAppId, customOffset: Pair<Float, Float>? = null) {
        startMenuOpen = false
        quickSettingsOpen = false
        val existing = windows.firstOrNull { it.appId == appId }
        if (existing != null) {
            focusWindow(existing.id)
            if (existing.minimized) {
                updateWindow(existing.id) { it.copy(minimized = false) }
            }
            return
        }
        val cascade = (openSeq++ % 6) * 24f
        val (x, y) = customOffset ?: (56f + cascade to 44f + cascade)
        val win = DesktopWindow(
            id = "${appId.name}_$openSeq",
            appId = appId,
            title = appId.title,
            xDp = x,
            yDp = y,
            widthDp = appId.defaultWidthDp,
            heightDp = appId.defaultHeightDp,
            zIndex = nextZ++,
        )
        windows.add(win)
        activeWindowId = win.id
    }

    fun closeWindow(id: String) {
        windows.removeAll { it.id == id }
        if (activeWindowId == id) {
            activeWindowId = windows.filterNot { it.minimized }.maxByOrNull { it.zIndex }?.id
        }
    }

    fun focusWindow(id: String) {
        val idx = windows.indexOfFirst { it.id == id }
        if (idx < 0) return
        val w = windows[idx]
        windows[idx] = w.copy(zIndex = nextZ++, minimized = false)
        activeWindowId = id
    }

    fun toggleMinimize(id: String) {
        updateWindow(id) { w ->
            val next = !w.minimized
            if (next && activeWindowId == id) {
                activeWindowId = windows.filter { it.id != id && !it.minimized }.maxByOrNull { it.zIndex }?.id
            } else if (!next) {
                activeWindowId = id
            }
            w.copy(minimized = next, zIndex = if (!next) nextZ++ else w.zIndex)
        }
    }

    fun toggleMaximize(id: String) {
        updateWindow(id) { w ->
            val next = if (w.snapMode == WindowSnapMode.MAXIMIZED) WindowSnapMode.NONE else WindowSnapMode.MAXIMIZED
            w.copy(snapMode = next, zIndex = nextZ++)
        }
        activeWindowId = id
    }

    fun snapWindow(id: String, mode: WindowSnapMode) {
        updateWindow(id) { w ->
            val next = if (w.snapMode == mode) WindowSnapMode.NONE else mode
            w.copy(snapMode = next, zIndex = nextZ++, minimized = false)
        }
        activeWindowId = id
    }

    fun moveWindow(id: String, dxDp: Float, dyDp: Float, maxW: Float, maxH: Float) {
        updateWindow(id) { w ->
            if (w.snapMode != WindowSnapMode.NONE) {
                w.copy(
                    snapMode = WindowSnapMode.NONE,
                    xDp = (w.xDp + dxDp).coerceIn(0f, (maxW - 140f).coerceAtLeast(0f)),
                    yDp = (w.yDp + dyDp).coerceIn(0f, (maxH - 80f).coerceAtLeast(0f)),
                )
            } else {
                w.copy(
                    xDp = (w.xDp + dxDp).coerceIn(-w.widthDp * 0.4f, (maxW - 120f).coerceAtLeast(0f)),
                    yDp = (w.yDp + dyDp).coerceIn(0f, (maxH - 64f).coerceAtLeast(0f)),
                )
            }
        }
    }

    fun resizeWindow(id: String, dwDp: Float, dhDp: Float) {
        updateWindow(id) { w ->
            w.copy(
                snapMode = WindowSnapMode.NONE,
                widthDp = (w.widthDp + dwDp).coerceIn(240f, 1100f),
                heightDp = (w.heightDp + dhDp).coerceIn(180f, 760f),
            )
        }
    }

    fun minimizeAll() {
        for (i in windows.indices) {
            windows[i] = windows[i].copy(minimized = true)
        }
        activeWindowId = null
        startMenuOpen = false
        quickSettingsOpen = false
    }

    private fun updateWindow(id: String, transform: (DesktopWindow) -> DesktopWindow) {
        val idx = windows.indexOfFirst { it.id == id }
        if (idx >= 0) {
            windows[idx] = transform(windows[idx])
        }
    }
}

enum class AppThemeMode(val label: String) {
    SYSTEM("System"),
    LIGHT("Light"),
    DARK("Dark"),
}

data class DesktopSettingsState(
    val style: DesktopStyle = DesktopStyle.ONE_DEX,
    val wallpaper: WallpaperPreset = WallpaperPreset.ONE_UI_OCEAN,
    val themeMode: AppThemeMode = AppThemeMode.SYSTEM,
    val dynamicColor: Boolean = true,
    val testWidth: Int = 1280,
    val testHeight: Int = 720,
    val testDpi: Int = 160,
    val cursorSpeed: Float = 1.45f,
    val showFpsOverlay: Boolean = true,
    val showDesktopIcons: Boolean = true,
    val pinnedPackages: Set<String> = emptySet(),
)

class DesktopPreferences(context: Context) {
    private val prefs = context.getSharedPreferences("omnidesk_prefs", Context.MODE_PRIVATE)
    private val _state = MutableStateFlow(load())
    val state: StateFlow<DesktopSettingsState> = _state.asStateFlow()

    private fun load(): DesktopSettingsState {
        val styleName = prefs.getString("style", DesktopStyle.ONE_DEX.name)
        val wallpaperName = prefs.getString("wallpaper", WallpaperPreset.ONE_UI_OCEAN.name)
        val themeName = prefs.getString("theme_mode", AppThemeMode.SYSTEM.name)
        return DesktopSettingsState(
            style = DesktopStyle.entries.firstOrNull { it.name == styleName } ?: DesktopStyle.ONE_DEX,
            wallpaper = WallpaperPreset.entries.firstOrNull { it.name == wallpaperName } ?: WallpaperPreset.ONE_UI_OCEAN,
            themeMode = AppThemeMode.entries.firstOrNull { it.name == themeName } ?: AppThemeMode.SYSTEM,
            dynamicColor = prefs.getBoolean("dynamic_color", true),
            testWidth = prefs.getInt("test_w", 1280),
            testHeight = prefs.getInt("test_h", 720),
            testDpi = prefs.getInt("test_dpi", 160),
            cursorSpeed = prefs.getFloat("cursor_speed", 1.45f),
            showFpsOverlay = prefs.getBoolean("show_fps", true),
            showDesktopIcons = prefs.getBoolean("show_icons", true),
            pinnedPackages = prefs.getStringSet("pinned_pkgs", emptySet())?.toSet() ?: emptySet(),
        )
    }

    fun setStyle(style: DesktopStyle, syncWallpaper: Boolean = true) {
        val nextWp = if (syncWallpaper) style.defaultWallpaper else _state.value.wallpaper
        prefs.edit().putString("style", style.name).putString("wallpaper", nextWp.name).apply()
        _state.value = _state.value.copy(style = style, wallpaper = nextWp)
    }

    fun setWallpaper(wp: WallpaperPreset) {
        prefs.edit().putString("wallpaper", wp.name).apply()
        _state.value = _state.value.copy(wallpaper = wp)
    }

    fun setThemeMode(mode: AppThemeMode) {
        prefs.edit().putString("theme_mode", mode.name).apply()
        _state.value = _state.value.copy(themeMode = mode)
    }

    fun setDynamicColor(enabled: Boolean) {
        prefs.edit().putBoolean("dynamic_color", enabled).apply()
        _state.value = _state.value.copy(dynamicColor = enabled)
    }

    fun setTestResolution(width: Int, height: Int, dpi: Int = _state.value.testDpi) {
        prefs.edit().putInt("test_w", width).putInt("test_h", height).putInt("test_dpi", dpi).apply()
        _state.value = _state.value.copy(testWidth = width, testHeight = height, testDpi = dpi)
    }

    fun setCursorSpeed(speed: Float) {
        val clamped = speed.coerceIn(0.6f, 3.0f)
        prefs.edit().putFloat("cursor_speed", clamped).apply()
        _state.value = _state.value.copy(cursorSpeed = clamped)
    }

    fun setShowFpsOverlay(show: Boolean) {
        prefs.edit().putBoolean("show_fps", show).apply()
        _state.value = _state.value.copy(showFpsOverlay = show)
    }

    fun setShowDesktopIcons(show: Boolean) {
        prefs.edit().putBoolean("show_icons", show).apply()
        _state.value = _state.value.copy(showDesktopIcons = show)
    }

    fun togglePinnedPackage(pkg: String) {
        val set = _state.value.pinnedPackages.toMutableSet()
        if (!set.add(pkg)) set.remove(pkg)
        prefs.edit().putStringSet("pinned_pkgs", set).apply()
        _state.value = _state.value.copy(pinnedPackages = set)
    }
}
