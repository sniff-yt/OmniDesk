package com.omnidesk.app.oem

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings

enum class DpAltModeSupport(val label: String) {
    FLAGSHIPS("Flagships (USB 3.x DP Alt)"),
    MOST_MODELS("Most Models Supported"),
    LIMITED("Select Flagships Only"),
    RARE("Rare / Mostly USB 2.0"),
    VARIES("Varies by Model"),
}

data class OemProfile(
    val id: String,
    val brand: String,
    val osSkin: String,
    val nativeDesktopName: String,
    val dpAltMode: DpAltModeSupport,
    val wirelessCastSupport: String,
    val recommendedMode: String,
    val shizukuQuirkTitle: String,
    val setupSteps: List<String>,
    val matchTokens: List<String>,
    val accentHex: Long,
)

data class DetectedDevice(
    val manufacturer: String,
    val brand: String,
    val model: String,
    val marketName: String,
    val androidVersion: String,
    val apiLevel: Int,
    val detectedSkin: String,
    val primaryAbi: String,
    val matchedProfile: OemProfile,
    val isGenericMatch: Boolean,
)

/**
 * Real device detector and compatibility matrix covering 20 Android OEM ecosystems.
 * Reads standard Build fields plus vendor SystemProperties reflectively with safe fallbacks.
 */
object OemCompatibility {

    val allProfiles: List<OemProfile> = listOf(
        OemProfile(
            id = "samsung",
            brand = "Samsung",
            osSkin = "One UI",
            nativeDesktopName = "Samsung DeX",
            dpAltMode = DpAltModeSupport.FLAGSHIPS,
            wirelessCastSupport = "Smart View / Miracast + Wireless DeX",
            recommendedMode = "USB-C DP Alt Mode or One DeX Presentation",
            shizukuQuirkTitle = "Good Lock / MultiStar & Battery Unrestricted",
            setupSteps = listOf(
                "Galaxy S, Note, Tab S, and newer Fold models include hardware USB-C DisplayPort Alt Mode.",
                "Galaxy A/M/F series typically use USB 2.0: use Wireless LAN Receiver or On-Device Landscape mode.",
                "Set OmniDesk Battery usage to Unrestricted so external displays stay active when the screen sleeps.",
                "Optional: use Shizuku to force freeform windows alongside or outside Samsung DeX.",
            ),
            matchTokens = listOf("samsung"),
            accentHex = 0xFF1E40AF,
        ),
        OemProfile(
            id = "xiaomi",
            brand = "Xiaomi",
            osSkin = "HyperOS / MIUI",
            nativeDesktopName = "Xiaomi Workstation (Tablets) / A16 Desktop",
            dpAltMode = DpAltModeSupport.LIMITED,
            wirelessCastSupport = "Cast / Wireless Display (Miracast)",
            recommendedMode = "External Display (flagships) or Wi-Fi LAN Receiver",
            shizukuQuirkTitle = "Enable 'USB debugging (Security settings)'",
            setupSteps = listOf(
                "Flagships with USB 3.2 (e.g., Xiaomi 13/14/15 Ultra, newer Pro) support wired HDMI output.",
                "In Developer Options, enable BOTH 'USB debugging' and 'USB debugging (Security settings)' for Shizuku flag toggles.",
                "Disable MIUI/HyperOS optimization only if Shizuku rejects freeform activity injection.",
                "Lock OmniDesk in Recents and enable Autostart to prevent HyperOS from killing the desktop service.",
            ),
            matchTokens = listOf("xiaomi", "mi "),
            accentHex = 0xFFEA580C,
        ),
        OemProfile(
            id = "redmi",
            brand = "Redmi",
            osSkin = "HyperOS / MIUI",
            nativeDesktopName = "No native phone DeX (OmniDesk fills the gap)",
            dpAltMode = DpAltModeSupport.RARE,
            wirelessCastSupport = "Miracast / Wireless Display + Wi-Fi LAN",
            recommendedMode = "Wi-Fi LAN Receiver or On-Device Landscape DeX",
            shizukuQuirkTitle = "Enable 'USB debugging (Security settings)' + Autostart",
            setupSteps = listOf(
                "Most Redmi and Redmi Note phones ship with USB 2.0 ports (no wired HDMI out).",
                "Use OmniDesk's Wireless LAN Receiver (http://<phone-ip>:8080) to project live to any laptop/TV browser.",
                "Or tap Launch Desktop on Phone for full landscape multi-window DeX right on the screen.",
                "For Shizuku freeform apps, turn on 'USB debugging (Security settings)' in Developer Options.",
            ),
            matchTokens = listOf("redmi"),
            accentHex = 0xFFDC2626,
        ),
        OemProfile(
            id = "poco",
            brand = "Poco",
            osSkin = "HyperOS for Poco",
            nativeDesktopName = "Floating Windows only (no PC mode)",
            dpAltMode = DpAltModeSupport.RARE,
            wirelessCastSupport = "Wireless Display (Miracast) + Wi-Fi LAN",
            recommendedMode = "Wi-Fi LAN Receiver or On-Device DeX",
            shizukuQuirkTitle = "HyperOS Security Debugging & No-Restrictions Battery",
            setupSteps = listOf(
                "Most Poco X/M/F models use USB 2.0 without DP Alt Mode; wireless casting is the cleanest external output.",
                "Enable 'USB debugging (Security settings)' in Developer Options before toggling Shizuku desktop flags.",
                "Turn on 'Force activities to be resizable' and 'Enable freeform windows' via Shizuku or ADB.",
            ),
            matchTokens = listOf("poco"),
            accentHex = 0xFFD97706,
        ),
        OemProfile(
            id = "vivo",
            brand = "Vivo",
            osSkin = "OriginOS / FuntouchOS",
            nativeDesktopName = "OriginOS Office Kit / A16 Desktop",
            dpAltMode = DpAltModeSupport.LIMITED,
            wirelessCastSupport = "Smart Mirroring + Wi-Fi LAN Receiver",
            recommendedMode = "HDMI (X-series USB 3.2) or Wi-Fi LAN Receiver",
            shizukuQuirkTitle = "Allow High Background Power Consumption",
            setupSteps = listOf(
                "Vivo X-series flagships (USB 3.2) support wired DisplayPort Alt Mode; Y/V/T series generally use USB 2.0.",
                "In Battery settings, enable 'High background power consumption' / Unrestricted for OmniDesk.",
                "Enable 'Allow floating windows' and 'Disable background freezing' in app info if the desktop pauses.",
                "Use Shizuku to toggle Android's freeform windowing flags on OriginOS / FuntouchOS.",
            ),
            matchTokens = listOf("vivo"),
            accentHex = 0xFF2563EB,
        ),
        OemProfile(
            id = "iqoo",
            brand = "iQOO",
            osSkin = "OriginOS / FuntouchOS",
            nativeDesktopName = "Small Window / External Display (flagships)",
            dpAltMode = DpAltModeSupport.LIMITED,
            wirelessCastSupport = "Smart Mirroring + Wi-Fi LAN Receiver",
            recommendedMode = "Wired Display (USB 3.x models) or On-Device / LAN",
            shizukuQuirkTitle = "Allow Autostart & Background Power",
            setupSteps = listOf(
                "Check if your iQOO USB-C port is USB 3.x (DP Alt Mode) or USB 2.0 (use Wi-Fi LAN Receiver).",
                "Grant Unrestricted battery & Autostart so Shizuku and OmniDesk QEMU sessions stay alive.",
                "Toggle 'Force desktop mode on secondary displays' inside OmniDesk's Shizuku panel.",
            ),
            matchTokens = listOf("iqoo"),
            accentHex = 0xFFEAB308,
        ),
        OemProfile(
            id = "oppo",
            brand = "Oppo",
            osSkin = "ColorOS",
            nativeDesktopName = "Oppo Connect / ColorOS Multi-Screen",
            dpAltMode = DpAltModeSupport.LIMITED,
            wirelessCastSupport = "Screencast (Miracast) + Wi-Fi LAN",
            recommendedMode = "External Display (Find X USB 3.x) or Wi-Fi LAN",
            shizukuQuirkTitle = "Turn ON 'Disable permission monitoring'",
            setupSteps = listOf(
                "Find X / Find N flagships support wired video out; Reno/A/F series usually require wireless display.",
                "ColorOS quirk: scroll to the bottom of Developer Options and toggle ON 'Disable permission monitoring' for Shizuku.",
                "Enable 'Allow background activity' and lock OmniDesk in recent apps for stable external sessions.",
            ),
            matchTokens = listOf("oppo"),
            accentHex = 0xFF059669,
        ),
        OemProfile(
            id = "oneplus",
            brand = "OnePlus",
            osSkin = "OxygenOS / ColorOS",
            nativeDesktopName = "OxygenOS External Display / A16 Desktop",
            dpAltMode = DpAltModeSupport.FLAGSHIPS,
            wirelessCastSupport = "Screencast + Wi-Fi LAN Receiver",
            recommendedMode = "USB-C HDMI/DP Hub (flagships) or Wi-Fi LAN",
            shizukuQuirkTitle = "Turn ON 'Disable permission monitoring'",
            setupSteps = listOf(
                "OnePlus 7–13+ numbered flagships with USB 3.x support DisplayPort Alt Mode over USB-C.",
                "Nord CE / Lite models use USB 2.0 — use OmniDesk's Wi-Fi LAN Receiver instead.",
                "In Developer Options, enable 'Disable permission monitoring' so Shizuku commands run cleanly.",
            ),
            matchTokens = listOf("oneplus"),
            accentHex = 0xFFE11D48,
        ),
        OemProfile(
            id = "realme",
            brand = "Realme",
            osSkin = "Realme UI (ColorOS base)",
            nativeDesktopName = "No native phone DeX (OmniDesk adds it)",
            dpAltMode = DpAltModeSupport.RARE,
            wirelessCastSupport = "Screencast + Wi-Fi LAN Receiver",
            recommendedMode = "Wi-Fi LAN Receiver or On-Device Landscape DeX",
            shizukuQuirkTitle = "Turn ON 'Disable permission monitoring'",
            setupSteps = listOf(
                "Most Realme phones ship with USB 2.0 ports without wired HDMI output; select GT flagships vary.",
                "Enable 'Disable permission monitoring' in Developer Options if using Shizuku for freeform windows.",
                "Use OmniDesk's built-in Wi-Fi LAN Receiver to open the live desktop in Chrome/Edge on any PC or TV.",
            ),
            matchTokens = listOf("realme"),
            accentHex = 0xFFF59E0B,
        ),
        OemProfile(
            id = "motorola",
            brand = "Motorola",
            osSkin = "Hello UI / My UX",
            nativeDesktopName = "Smart Connect (Ready For)",
            dpAltMode = DpAltModeSupport.FLAGSHIPS,
            wirelessCastSupport = "Miracast / Smart Connect Wireless",
            recommendedMode = "USB-C DP Alt Mode (Edge) or OmniDesk Presentation",
            shizukuQuirkTitle = "Clean Android — minimal background killing",
            setupSteps = listOf(
                "Motorola Edge / Razr / ThinkPhone models often include USB-C DisplayPort Alt Mode.",
                "Moto G series generally lacks wired video out — use OmniDesk Wireless LAN or On-Device mode.",
                "You can choose OmniDesk's Presentation display alongside or instead of Motorola Smart Connect.",
            ),
            matchTokens = listOf("motorola", "moto"),
            accentHex = 0xFF0284C7,
        ),
        OemProfile(
            id = "pixel",
            brand = "Google Pixel",
            osSkin = "Pixel UI",
            nativeDesktopName = "Android 16 Desktop Windowing",
            dpAltMode = DpAltModeSupport.FLAGSHIPS,
            wirelessCastSupport = "Cast (Chromecast) + Wi-Fi LAN Receiver",
            recommendedMode = "USB-C DP Alt Mode (Pixel 8+) or Pixel Desk Theme",
            shizukuQuirkTitle = "Native Wireless Debugging + AVF/pKVM on newer Pixels",
            setupSteps = listOf(
                "Pixel 8 / 9 / 10+ series support DisplayPort Alt Mode over USB-C natively.",
                "Pixel 7 and older lack wired DP output — use Wi-Fi LAN Receiver or On-Device Landscape mode.",
                "Wireless Debugging + Shizuku work cleanly out of the box with no extra vendor security switches.",
            ),
            matchTokens = listOf("google", "pixel"),
            accentHex = 0xFF4F46E5,
        ),
        OemProfile(
            id = "nothing",
            brand = "Nothing / CMF",
            osSkin = "Nothing OS",
            nativeDesktopName = "A16 External Desktop (select models)",
            dpAltMode = DpAltModeSupport.RARE,
            wirelessCastSupport = "Cast + Wi-Fi LAN Receiver",
            recommendedMode = "Wi-Fi LAN Receiver or On-Device Landscape DeX",
            shizukuQuirkTitle = "Near-stock Android — clean Shizuku compatibility",
            setupSteps = listOf(
                "Nothing Phone / CMF models typically ship with USB 2.0 (verify DP Alt Mode on newer flagships).",
                "Wireless LAN Receiver gives instant lag-free desktop access from any browser on your Wi-Fi.",
                "Shizuku & Wireless Debugging work with zero hidden vendor switches.",
            ),
            matchTokens = listOf("nothing", "cmf"),
            accentHex = 0xFF334155,
        ),
        OemProfile(
            id = "honor",
            brand = "Honor",
            osSkin = "MagicOS",
            nativeDesktopName = "Honor Magic Desktop (Easy Projection)",
            dpAltMode = DpAltModeSupport.LIMITED,
            wirelessCastSupport = "Wireless Projection + Wi-Fi LAN",
            recommendedMode = "USB-C HDMI (Magic series) or Wireless Projection",
            shizukuQuirkTitle = "Enable 'Allow ADB debugging in charge-only mode'",
            setupSteps = listOf(
                "Magic flagship phones support wired DisplayPort Alt Mode and built-in desktop projection.",
                "In App Launch settings, switch OmniDesk to 'Manage manually' so background services stay live.",
                "Use Shizuku to unlock extra freeform sizing across third-party apps.",
            ),
            matchTokens = listOf("honor"),
            accentHex = 0xFF0EA5E9,
        ),
        OemProfile(
            id = "huawei",
            brand = "Huawei",
            osSkin = "EMUI / HarmonyOS",
            nativeDesktopName = "Easy Projection / Desktop Mode",
            dpAltMode = DpAltModeSupport.FLAGSHIPS,
            wirelessCastSupport = "Wireless Projection + Wi-Fi LAN",
            recommendedMode = "USB-C DP Alt Mode (Mate / P / Pura) or Wireless",
            shizukuQuirkTitle = "Allow ADB in charge-only mode + Manual Launch",
            setupSteps = listOf(
                "Mate, P, and Pura flagships support DisplayPort Alt Mode over USB 3.x.",
                "Set Battery → App Launch → OmniDesk to Manual (Allow auto-launch & run in background).",
                "Use OmniDesk's standalone desktop themes if you want Ubuntu, Plasma, or One DeX styling.",
            ),
            matchTokens = listOf("huawei"),
            accentHex = 0xFFBE123C,
        ),
        OemProfile(
            id = "asus",
            brand = "Asus",
            osSkin = "ZenUI / ROG UI",
            nativeDesktopName = "ROG Desktop / External Display",
            dpAltMode = DpAltModeSupport.FLAGSHIPS,
            wirelessCastSupport = "Miracast + Wi-Fi LAN Receiver",
            recommendedMode = "USB-C Side Port DP Alt Mode (ROG) or LAN",
            shizukuQuirkTitle = "Keep side USB-C port for video out on ROG Phone",
            setupSteps = listOf(
                "ROG Phone series supports wired DisplayPort output (use the side USB-C port on dual-port models).",
                "Zenfone USB 2.0 models work great with OmniDesk's Wi-Fi LAN Receiver and On-Device mode.",
                "High refresh & generous RAM make ROG devices ideal for the built-in IsoBox QEMU Test Lab.",
            ),
            matchTokens = listOf("asus", "rog", "zenfone"),
            accentHex = 0xFF7C3AED,
        ),
        OemProfile(
            id = "sony",
            brand = "Sony",
            osSkin = "Xperia UI",
            nativeDesktopName = "External Monitor / A16 Desktop",
            dpAltMode = DpAltModeSupport.MOST_MODELS,
            wirelessCastSupport = "Cast + Wi-Fi LAN Receiver",
            recommendedMode = "USB-C DP Alt Mode (Xperia 1 / 5 series)",
            shizukuQuirkTitle = "Near-stock Android — clean Shizuku support",
            setupSteps = listOf(
                "Xperia 1 and 5 flagships feature USB 3.x ports with DisplayPort Alt Mode support.",
                "Enable freeform windowing via Shizuku for multi-window third-party apps on external displays.",
            ),
            matchTokens = listOf("sony", "xperia"),
            accentHex = 0xFF0F766E,
        ),
        OemProfile(
            id = "nokia",
            brand = "Nokia / HMD",
            osSkin = "Stock Android",
            nativeDesktopName = "A16 Desktop (select models)",
            dpAltMode = DpAltModeSupport.RARE,
            wirelessCastSupport = "Cast + Wi-Fi LAN Receiver",
            recommendedMode = "Wi-Fi LAN Receiver or On-Device Landscape DeX",
            shizukuQuirkTitle = "Clean Android — follow standard Wireless Debugging steps",
            setupSteps = listOf(
                "Most Nokia/HMD devices use USB 2.0 ports without wired DisplayPort output.",
                "Use Wi-Fi LAN Receiver or On-Device Landscape Desktop mode right away with zero root.",
            ),
            matchTokens = listOf("nokia", "hmd"),
            accentHex = 0xFF1D4ED8,
        ),
        OemProfile(
            id = "infinix",
            brand = "Infinix",
            osSkin = "XOS",
            nativeDesktopName = "No native phone DeX (OmniDesk fills the gap)",
            dpAltMode = DpAltModeSupport.RARE,
            wirelessCastSupport = "Screencast + Wi-Fi LAN Receiver",
            recommendedMode = "Wi-Fi LAN Receiver or On-Device Landscape DeX",
            shizukuQuirkTitle = "Whitelist OmniDesk in Phone Master / Power Marathon",
            setupSteps = listOf(
                "Infinix phones generally use USB 2.0; use OmniDesk's Wi-Fi LAN Receiver to cast to a PC/TV browser.",
                "Disable battery optimization so QEMU Test Lab and desktop sessions don't pause in the background.",
            ),
            matchTokens = listOf("infinix"),
            accentHex = 0xFF16A34A,
        ),
        OemProfile(
            id = "tecno",
            brand = "Tecno",
            osSkin = "HiOS",
            nativeDesktopName = "No native phone DeX (OmniDesk fills the gap)",
            dpAltMode = DpAltModeSupport.RARE,
            wirelessCastSupport = "Screencast + Wi-Fi LAN Receiver",
            recommendedMode = "Wi-Fi LAN Receiver or On-Device Landscape DeX",
            shizukuQuirkTitle = "Whitelist OmniDesk in Power Marathon",
            setupSteps = listOf(
                "Most Tecno devices lack wired HDMI out over USB-C — Wi-Fi LAN Receiver works on any browser.",
                "On-Device Landscape DeX also gives you floating windows right on the phone screen.",
            ),
            matchTokens = listOf("tecno"),
            accentHex = 0xFF0369A1,
        ),
        OemProfile(
            id = "generic",
            brand = "Lava / Other Android",
            osSkin = "Stock / Custom Android",
            nativeDesktopName = "Standard Android External / Desktop Mode",
            dpAltMode = DpAltModeSupport.VARIES,
            wirelessCastSupport = "Miracast / Cast + Wi-Fi LAN Receiver",
            recommendedMode = "Auto-detect External Display, LAN Receiver, or On-Device",
            shizukuQuirkTitle = "Standard Android Developer Options & Shizuku",
            setupSteps = listOf(
                "If your phone supports USB-C DisplayPort Alt Mode, plug in an HDMI hub to trigger Presentation mode.",
                "If your USB-C port is data/charging only, use the Wireless LAN Receiver at http://<phone-ip>:8080.",
                "Enable Wireless Debugging + Shizuku to unlock true freeform windows for installed Android apps.",
            ),
            matchTokens = listOf("lava", "micromax", "itel", "sharp", "zte", "nubia", "redmagic", "lenovo", "meizu", "fairphone"),
            accentHex = 0xFF475569,
        ),
    )

    fun detectCurrentDevice(): DetectedDevice {
        val manufacturer = Build.MANUFACTURER.orEmpty()
        val brand = Build.BRAND.orEmpty()
        val model = Build.MODEL.orEmpty()
        val marketName = getSystemProperty("ro.product.vendor.marketname")
            .ifBlank { getSystemProperty("ro.product.marketname") }
            .ifBlank { "$manufacturer $model".trim() }

        val fingerprint = "$manufacturer $brand $model".lowercase()
        val matched = allProfiles.firstOrNull { profile ->
            profile.id != "generic" && profile.matchTokens.any { token -> fingerprint.contains(token) }
        }
        val profile = matched ?: allProfiles.last()

        return DetectedDevice(
            manufacturer = manufacturer.ifBlank { "Android" },
            brand = brand.ifBlank { manufacturer.ifBlank { "Android" } },
            model = model.ifBlank { "Device" },
            marketName = marketName,
            androidVersion = Build.VERSION.RELEASE.orEmpty().ifBlank { "?" },
            apiLevel = Build.VERSION.SDK_INT,
            detectedSkin = detectOsSkin(profile),
            primaryAbi = Build.SUPPORTED_ABIS?.firstOrNull() ?: "unknown",
            matchedProfile = profile,
            isGenericMatch = matched == null,
        )
    }

    private fun detectOsSkin(profile: OemProfile): String {
        val hyperOs = getSystemProperty("ro.mi.os.version.name")
        if (hyperOs.isNotBlank()) return "HyperOS $hyperOs"
        val miui = getSystemProperty("ro.miui.ui.version.name")
        if (miui.isNotBlank()) return "MIUI $miui"
        val oneUi = getSystemProperty("ro.build.version.oneui")
        if (oneUi.isNotBlank()) return "One UI (${oneUi.take(1)}.${oneUi.drop(1).take(1)})"
        val oplus = getSystemProperty("ro.build.version.oplusrom")
        if (oplus.isNotBlank()) return "${profile.osSkin} $oplus"
        val oppo = getSystemProperty("ro.build.version.opporom")
        if (oppo.isNotBlank()) return "ColorOS $oppo"
        val vivo = getSystemProperty("ro.vivo.os.version")
        if (vivo.isNotBlank()) return "${profile.osSkin} $vivo"
        val magic = getSystemProperty("ro.build.version.magic")
        if (magic.isNotBlank()) return "MagicOS $magic"
        val emui = getSystemProperty("ro.build.version.emui")
        if (emui.isNotBlank()) return emui
        return profile.osSkin
    }

    @Suppress("PrivateApi")
    private fun getSystemProperty(key: String): String = runCatching {
        val cls = Class.forName("android.os.SystemProperties")
        val method = cls.getMethod("get", String::class.java, String::class.java)
        (method.invoke(null, key, "") as? String).orEmpty().trim()
    }.getOrDefault("")

    fun openDeveloperOptions(context: Context): Boolean = launchSafe(context) {
        Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS)
    }

    fun openCastSettings(context: Context): Boolean = launchSafe(context) {
        Intent(Settings.ACTION_CAST_SETTINGS)
    }

    fun openDisplaySettings(context: Context): Boolean = launchSafe(context) {
        Intent(Settings.ACTION_DISPLAY_SETTINGS)
    }

    fun openAppDetails(context: Context): Boolean = launchSafe(context) {
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.fromParts("package", context.packageName, null)
        }
    }

    fun openShizukuOrDownload(context: Context): Boolean {
        val launch = context.packageManager.getLaunchIntentForPackage("moe.shizuku.privileged.api")
        if (launch != null) {
            return runCatching {
                launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(launch)
                true
            }.getOrDefault(false)
        }
        return launchSafe(context) {
            Intent(Intent.ACTION_VIEW, Uri.parse("https://shizuku.rikka.app/download/"))
        }
    }

    private fun launchSafe(context: Context, intentBuilder: () -> Intent): Boolean = runCatching {
        val intent = intentBuilder().addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
        true
    }.getOrDefault(false)
}
