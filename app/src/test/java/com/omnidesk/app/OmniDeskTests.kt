package com.omnidesk.app

import com.omnidesk.app.linux.LinuxDesktopEnv
import com.omnidesk.app.oem.OemCompatibility
import com.omnidesk.app.qemu.data.BootFirmware
import com.omnidesk.app.qemu.data.IsoCatalog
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
        val envs = LinuxDesktopEnv.entries
        assertEquals(4, envs.size)
        envs.forEach { env ->
            assertTrue(env.packages.contains("tigervnc"))
            assertTrue(env.packages.contains("dbus-x11"))
            assertTrue(env.launchSnippet.isNotBlank())
            assertTrue(env.checkBinary.isNotBlank())
        }
        assertTrue(LinuxDesktopEnv.MATE.packages.contains("mate-session-manager"))

        val byId = IsoCatalog.entries.associateBy { it.id }
        assertFalse("Legacy debian-netinst should be removed", byId.containsKey("debian-netinst"))

        val requiredDirectIds = listOf(
            "android-x86-rooted",
            "bliss-os-16",
            "magisk-root",
            "tinycore-gui",
            "coreplus-gui",
        )
        requiredDirectIds.forEach { id ->
            val entry = byId[id]
            assertNotNull("Missing catalog entry: $id", entry)
            assertTrue("Missing directDownloadUrl for $id", !entry!!.directDownloadUrl.isNullOrBlank())
        }
    }
}
