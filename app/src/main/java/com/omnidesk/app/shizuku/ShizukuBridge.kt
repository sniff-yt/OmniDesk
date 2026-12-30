package com.omnidesk.app.shizuku

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import rikka.shizuku.Shizuku
import rikka.shizuku.ShizukuRemoteProcess
import java.io.BufferedReader
import java.io.InputStreamReader
import java.lang.reflect.Method

data class DesktopFlagItem(
    val key: String,
    val title: String,
    val description: String,
    val currentValue: String = "unknown",
) {
    val isEnabled: Boolean get() = currentValue == "1"
    val adbEnableCommand: String get() = "adb shell settings put global $key 1"
    val adbDisableCommand: String get() = "adb shell settings put global $key 0"
}

data class ShizukuStatus(
    val installed: Boolean = false,
    val binderAlive: Boolean = false,
    val permissionGranted: Boolean = false,
    val uid: Int = -1,
    val flags: List<DesktopFlagItem> = defaultFlags(),
    val lastOutput: String = "",
) {
    val isReady: Boolean get() = binderAlive && permissionGranted

    companion object {
        fun defaultFlags(): List<DesktopFlagItem> = listOf(
            DesktopFlagItem(
                key = "enable_freeform_support",
                title = "Freeform Windows",
                description = "Allows Android apps to open in floating, resizable desktop windows.",
            ),
            DesktopFlagItem(
                key = "force_resizable_activities",
                title = "Force Resizable Apps",
                description = "Makes locked portrait apps resize cleanly on monitors and external displays.",
            ),
            DesktopFlagItem(
                key = "force_desktop_mode_on_external_displays",
                title = "Force External Desktop Mode",
                description = "Triggers AOSP desktop mode on HDMI/DP monitors even when OEMs hide it.",
            ),
            DesktopFlagItem(
                key = "enable_non_resizable_multi_window",
                title = "Non-Resizable Multi-Window",
                description = "Permits older apps and games inside split-screen or freeform windows.",
            ),
        )
    }
}

/**
 * Optional non-root privileged bridge powered by Shizuku (ADB shell UID 2000).
 * Falls back cleanly with exact copyable `adb shell` commands when Shizuku isn't active.
 */
class ShizukuBridge(private val context: Context) {

    private val _status = MutableStateFlow(ShizukuStatus())
    val status: StateFlow<ShizukuStatus> = _status.asStateFlow()

    private val binderReceivedListener = Shizuku.OnBinderReceivedListener { refresh() }
    private val binderDeadListener = Shizuku.OnBinderDeadListener { refresh() }
    private val permissionResultListener = Shizuku.OnRequestPermissionResultListener { requestCode, _ ->
        if (requestCode == REQUEST_CODE) refresh()
    }

    init {
        runCatching {
            Shizuku.addBinderReceivedListenerSticky(binderReceivedListener)
            Shizuku.addBinderDeadListener(binderDeadListener)
            Shizuku.addRequestPermissionResultListener(permissionResultListener)
        }
        refresh()
    }

    fun release() {
        runCatching {
            Shizuku.removeBinderReceivedListener(binderReceivedListener)
            Shizuku.removeBinderDeadListener(binderDeadListener)
            Shizuku.removeRequestPermissionResultListener(permissionResultListener)
        }
    }

    fun refresh() {
        val installed = isShizukuInstalled()
        val binderAlive = runCatching { Shizuku.pingBinder() }.getOrDefault(false)
        val granted = if (binderAlive) {
            runCatching {
                !Shizuku.isPreV11() && Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
            }.getOrDefault(false)
        } else {
            false
        }
        val uid = if (granted) runCatching { Shizuku.getUid() }.getOrDefault(-1) else -1
        _status.value = _status.value.copy(
            installed = installed,
            binderAlive = binderAlive,
            permissionGranted = granted,
            uid = uid,
        )
    }

    fun requestPermission() {
        runCatching {
            if (Shizuku.pingBinder() && !Shizuku.isPreV11()) {
                Shizuku.requestPermission(REQUEST_CODE)
            }
        }
    }

    suspend fun refreshFlags() {
        refresh()
        if (!_status.value.isReady) return
        val updated = _status.value.flags.map { flag ->
            val result = execShell("settings get global ${flag.key}")
            val cleaned = result.output.trim().lineSequence().firstOrNull()?.trim().orEmpty()
            flag.copy(currentValue = if (cleaned == "1" || cleaned == "0") cleaned else "0")
        }
        _status.value = _status.value.copy(flags = updated, lastOutput = "Synced ${updated.size} global desktop flags.")
    }

    suspend fun setGlobalFlag(key: String, enabled: Boolean): Boolean {
        val value = if (enabled) "1" else "0"
        val res = execShell("settings put global $key $value")
        val updatedFlags = _status.value.flags.map {
            if (it.key == key && res.success) it.copy(currentValue = value) else it
        }
        _status.value = _status.value.copy(
            flags = updatedFlags,
            lastOutput = if (res.success) {
                "Set $key = $value (reboot may be needed on some OEM skins)."
            } else {
                res.output.ifBlank { "Shizuku command failed." }
            },
        )
        return res.success
    }

    /**
     * Launches a real installed Android app onto `displayId` in freeform windowing mode (`5`)
     * via Shizuku when authorized. Returns (success, message).
     */
    suspend fun launchAppOnDisplay(
        packageName: String,
        activityName: String,
        displayId: Int,
        freeform: Boolean = true,
    ): Pair<Boolean, String> {
        val component = "$packageName/$activityName"
        val windowMode = if (freeform) "--windowingMode 5" else ""
        val cmd = "am start --display $displayId $windowMode -n $component".replace(Regex("\\s+"), " ").trim()
        if (!_status.value.isReady) {
            return false to "Shizuku not active. Run via ADB:\n$cmd"
        }
        val res = execShell(cmd)
        val msg = if (res.success) {
            "Launched $packageName on Display #$displayId"
        } else {
            res.output.ifBlank { "Failed to launch $component" }
        }
        _status.value = _status.value.copy(lastOutput = msg)
        return res.success to msg
    }

    suspend fun queryDisplays(): String = execShell("dumpsys display | grep -E 'DisplayId=|DisplayInfo'").output

    data class ShellResult(val success: Boolean, val exitCode: Int, val output: String)

    private suspend fun execShell(command: String): ShellResult = withContext(Dispatchers.IO) {
        if (!_status.value.isReady) {
            return@withContext ShellResult(false, -1, "Shizuku permission not granted.")
        }
        return@withContext try {
            val method: Method = Shizuku::class.java.getDeclaredMethod(
                "newProcess",
                Array<String>::class.java,
                Array<String>::class.java,
                String::class.java,
            ).apply { isAccessible = true }
            val process = method.invoke(null, arrayOf("sh", "-c", command), null, null) as ShizukuRemoteProcess
            val out = BufferedReader(InputStreamReader(process.inputStream)).readText()
            val err = BufferedReader(InputStreamReader(process.errorStream)).readText()
            val code = process.waitFor()
            val combined = listOf(out.trim(), err.trim()).filter { it.isNotBlank() }.joinToString("\n")
            ShellResult(code == 0, code, combined)
        } catch (t: Throwable) {
            ShellResult(false, -1, t.message ?: t::class.java.simpleName)
        }
    }

    private fun isShizukuInstalled(): Boolean = runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.packageManager.getPackageInfo("moe.shizuku.privileged.api", PackageManager.PackageInfoFlags.of(0))
        } else {
            @Suppress("DEPRECATION")
            context.packageManager.getPackageInfo("moe.shizuku.privileged.api", 0)
        }
        true
    }.getOrDefault(false)

    companion object {
        const val REQUEST_CODE = 4201
    }
}
