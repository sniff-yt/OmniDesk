package com.omnidesk.app

import com.omnidesk.app.desktop.DesktopAppId
import com.omnidesk.app.desktop.DesktopStyle
import com.omnidesk.app.desktop.DesktopWindowController
import com.omnidesk.app.desktop.WallpaperPreset
import com.omnidesk.app.desktop.WindowSnapMode
import com.omnidesk.app.desktop.evalSimpleExpression
import com.omnidesk.app.oem.OemCompatibility
import com.omnidesk.app.qemu.data.BootFirmware
import com.omnidesk.app.qemu.data.RuntimeEnvironmentStatus
import com.omnidesk.app.qemu.data.VmConfig
import com.omnidesk.app.qemu.data.VmExecutionMode
import com.omnidesk.app.qemu.data.VmPreset
import com.omnidesk.app.qemu.engine.QemuCommandBuilder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OmniDeskTests {

    @Test
    fun oemMatrixCoversAllMajorBrandsWithUniqueIds() {
        val profiles = OemCompatibility.allProfiles
        assertTrue("Expected at least 20 OEM profiles", profiles.size >= 20)
        assertEquals(profiles.size, profiles.map { it.id }.toSet().size)

        val expectedIds = setOf(
            "samsung", "xiaomi", "redmi", "poco", "vivo", "iqoo",
            "oppo", "oneplus", "realme", "motorola", "pixel",
            "nothing", "honor", "huawei", "asus", "sony",
            "nokia", "infinix", "tecno", "generic",
        )
        assertTrue(profiles.map { it.id }.toSet().containsAll(expectedIds))
        profiles.forEach { p ->
            assertTrue("Missing setup steps for ${p.brand}", p.setupSteps.isNotEmpty())
            assertTrue("Missing OS skin for ${p.brand}", p.osSkin.isNotBlank())
        }
    }

    @Test
    fun desktopThemesAndWallpapersAreComplete() {
        assertEquals(5, DesktopStyle.entries.size)
        assertTrue(WallpaperPreset.entries.size >= 5)
        DesktopStyle.entries.forEach { style ->
            assertTrue(style.defaultWallpaper.colors.size >= 3)
            assertTrue(style.label.isNotBlank())
        }
    }

    @Test
    fun windowControllerManagesLifecycleAndSnapping() {
        val ctrl = DesktopWindowController()
        assertEquals(2, ctrl.windows.size)

        ctrl.openApp(DesktopAppId.CALCULATOR)
        val calc = ctrl.windows.firstOrNull { it.appId == DesktopAppId.CALCULATOR }
        assertNotNull(calc)
        assertEquals(calc!!.id, ctrl.activeWindowId)

        ctrl.snapWindow(calc.id, WindowSnapMode.LEFT_HALF)
        assertEquals(WindowSnapMode.LEFT_HALF, ctrl.windows.first { it.id == calc.id }.snapMode)

        ctrl.toggleMaximize(calc.id)
        assertEquals(WindowSnapMode.MAXIMIZED, ctrl.windows.first { it.id == calc.id }.snapMode)

        ctrl.toggleMinimize(calc.id)
        assertTrue(ctrl.windows.first { it.id == calc.id }.minimized)

        ctrl.resizeWindow(calc.id, 100f, 80f)
        val resized = ctrl.windows.first { it.id == calc.id }
        assertEquals(WindowSnapMode.NONE, resized.snapMode)
        assertTrue(resized.widthDp > calc.widthDp)

        ctrl.moveWindow(calc.id, 40f, 30f, 1280f, 720f)
        assertTrue(ctrl.windows.first { it.id == calc.id }.xDp >= 0f)

        ctrl.closeWindow(calc.id)
        assertFalse(ctrl.windows.any { it.id == calc.id })

        ctrl.minimizeAll()
        assertTrue(ctrl.windows.all { it.minimized })
    }

    @Test
    fun calculatorEvaluatesExpressionsAccurately() {
        assertEquals("14", evalSimpleExpression("2+3×4"))
        assertEquals("20", evalSimpleExpression("(2+3)×4"))
        assertEquals("2.5", evalSimpleExpression("5÷2"))
        assertEquals("Err", evalSimpleExpression("10÷0"))
        assertEquals("0", evalSimpleExpression(""))
    }

    @Test
    fun qemuCommandBuilderProducesValidUnixSocketArgs() {
        val vm = VmConfig(
            id = "test-alpine",
            name = "Alpine Virt",
            preset = VmPreset.LINUX_MODERN,
            executionMode = VmExecutionMode.LOCAL_BINARY,
            isoDisplayName = "alpine-virt-3.21.3-x86_64.iso",
            isoPathOverride = "/isos/alpine-virt-3.21.3-x86_64.iso",
            ramMb = 1024,
            cpuCores = 2,
            firmware = BootFirmware.UEFI_OVMF,
        )
        val env = RuntimeEnvironmentStatus(
            qemuBinaryPath = "/usr/bin/qemu-system-x86_64",
            qemuBinaryReady = true,
            ovmfCodePath = "/firmware/OVMF_CODE.fd",
            ovmfCodeReady = true,
            ovmfVarsTemplatePath = "/firmware/OVMF_VARS.fd",
            ovmfVarsReady = true,
            swtpmPath = "",
            swtpmReady = false,
            virtioIsoPath = "",
            virtioIsoReady = false,
        )
        val args = QemuCommandBuilder.buildArguments(
            vm = vm,
            env = env,
            hasKvm = false,
            displaySocketPath = "/run/display_test.sock",
        )
        assertTrue(args.contains("-m"))
        assertTrue(args.contains("1024M"))
        assertTrue(args.any { it.contains("/run/display_test.sock") })
    }

    @Test
    fun tvPlatformClassificationAndGuidesAreComplete() {
        val guides = com.omnidesk.app.tv.TvDiscoveryManager.tvBrandGuides
        assertTrue(guides.size >= 7)
        val platforms = guides.map { it.platform }.toSet()
        assertTrue(platforms.contains(com.omnidesk.app.tv.TvPlatform.GOOGLE_TV))
        assertTrue(platforms.contains(com.omnidesk.app.tv.TvPlatform.SAMSUNG_TIZEN))
        assertTrue(platforms.contains(com.omnidesk.app.tv.TvPlatform.LG_WEBOS))
        assertTrue(platforms.contains(com.omnidesk.app.tv.TvPlatform.FIRE_TV))
        assertTrue(platforms.contains(com.omnidesk.app.tv.TvPlatform.ROKU))

        assertEquals(
            com.omnidesk.app.tv.TvPlatform.SAMSUNG_TIZEN,
            com.omnidesk.app.tv.TvDiscoveryManager.classifyPlatform("Samsung QN90C", "Samsung", "Tizen", com.omnidesk.app.tv.TvPlatform.DLNA_GENERIC),
        )
        assertEquals(
            com.omnidesk.app.tv.TvPlatform.GOOGLE_TV,
            com.omnidesk.app.tv.TvDiscoveryManager.classifyPlatform("Living Room TV", "Sony", "BRAVIA Google TV", com.omnidesk.app.tv.TvPlatform.DLNA_GENERIC),
        )
        assertEquals(
            com.omnidesk.app.tv.TvPlatform.LG_WEBOS,
            com.omnidesk.app.tv.TvDiscoveryManager.classifyPlatform("LG OLED C4", "LGE", "webOS", com.omnidesk.app.tv.TvPlatform.DLNA_GENERIC),
        )
        assertEquals(
            com.omnidesk.app.tv.TvPlatform.ROKU,
            com.omnidesk.app.tv.TvDiscoveryManager.classifyPlatform("TCL Roku TV", "Roku", "ECP", com.omnidesk.app.tv.TvPlatform.DLNA_GENERIC),
        )
        assertEquals(
            com.omnidesk.app.tv.TvPlatform.FIRE_TV,
            com.omnidesk.app.tv.TvDiscoveryManager.classifyPlatform("FireTV Stick 4K", "Amazon", "AFTMM", com.omnidesk.app.tv.TvPlatform.DLNA_GENERIC),
        )
    }

    @Test
    fun nativeLinuxEnvsAndGuiIsosAreConfigured() {
        val envs = com.omnidesk.app.linux.LinuxDesktopEnv.entries
        assertEquals(4, envs.size)
        envs.forEach { env ->
            assertTrue(env.packages.contains("tigervnc"))
            assertTrue(env.packages.contains("dbus-x11"))
            assertTrue(env.launchSnippet.isNotBlank())
        }
        val catalogIds = com.omnidesk.app.qemu.data.IsoCatalog.entries.map { it.id }.toSet()
        assertTrue(catalogIds.contains("tinycore-gui"))
        assertTrue(catalogIds.contains("coreplus-gui"))
    }
}
