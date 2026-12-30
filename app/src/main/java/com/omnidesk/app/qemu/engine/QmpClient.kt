package com.omnidesk.app.qemu.engine

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.InetSocketAddress
import java.net.Socket

/**
 * Lightweight QMP (QEMU Machine Protocol) TCP JSON client for live VM power control,
 * pause/resume, status queries, and CD-ROM ISO hot-swapping during Windows installation.
 */
class QmpClient(
    private val host: String,
    private val port: Int,
) {
    suspend fun sendCommand(
        execute: String,
        arguments: JSONObject? = null,
    ): Result<JSONObject> = withContext(Dispatchers.IO) {
        runCatching {
            Socket().use { socket ->
                socket.connect(InetSocketAddress(host, port), 3000)
                socket.soTimeout = 4000
                val reader = BufferedReader(InputStreamReader(socket.getInputStream()))
                val writer = BufferedWriter(OutputStreamWriter(socket.getOutputStream()))

                // Read QMP greeting banner
                reader.readLine() ?: error("Empty QMP greeting")

                // Negotiate capabilities
                writer.write("""{"execute":"qmp_capabilities"}""" + "\n")
                writer.flush()
                readResponseLine(reader)

                // Execute target command
                val payload = JSONObject().apply {
                    put("execute", execute)
                    if (arguments != null) put("arguments", arguments)
                }
                writer.write(payload.toString() + "\n")
                writer.flush()

                val responseLine = readResponseLine(reader)
                JSONObject(responseLine)
            }
        }
    }

    suspend fun acpiPowerDown() = sendCommand("system_powerdown")
    suspend fun hardReset() = sendCommand("system_reset")
    suspend fun quit() = sendCommand("quit")
    suspend fun pause() = sendCommand("stop")
    suspend fun resume() = sendCommand("cont")
    suspend fun queryStatus() = sendCommand("query-status")

    suspend fun ejectCdrom(deviceId: String = "installiso") = sendCommand(
        "eject",
        JSONObject().put("device", deviceId).put("force", true),
    )

    suspend fun swapCdromIso(isoPath: String, deviceId: String = "installiso") = sendCommand(
        "change",
        JSONObject()
            .put("device", deviceId)
            .put("target", isoPath)
            .put("arg", "raw"),
    )

    suspend fun swapFloppy(imgPath: String, deviceId: String = "floppy0") = sendCommand(
        "change",
        JSONObject()
            .put("device", deviceId)
            .put("target", imgPath)
            .put("arg", "raw"),
    )

    suspend fun ejectFloppy(deviceId: String = "floppy0") = sendCommand(
        "eject",
        JSONObject().put("device", deviceId).put("force", true),
    )

    suspend fun setNetworkLink(up: Boolean, netId: String = "net0") = sendCommand(
        "set_link",
        JSONObject().put("name", netId).put("up", up),
    )

    /** Hot-scales live guest RAM via virtio-balloon-pci (value in MB). */
    suspend fun setBalloonRamMb(ramMb: Int) = sendCommand(
        "balloon",
        JSONObject().put("value", ramMb.coerceIn(64, 32768).toLong() * 1024L * 1024L),
    )

    /** Hot-plugs a USB storage image into a running VM via HMP drive_add + QMP device_add. */
    suspend fun hotplugUsbDrive(imagePath: String, driveId: String = "usbhot0", format: String = "raw"): Result<JSONObject> {
        val safePath = imagePath.replace("\"", "")
        val hmpAdd = sendCommand(
            "human-monitor-command",
            JSONObject().put("command-line", "drive_add 0 id=$driveId,if=none,file=$safePath,format=$format"),
        )
        if (hmpAdd.isFailure) return hmpAdd
        return sendCommand(
            "device_add",
            JSONObject()
                .put("driver", "usb-storage")
                .put("id", "${driveId}_dev")
                .put("drive", driveId)
                .put("removable", true),
        )
    }

    /** Hot-unplugs a previously hot-plugged device by QOM id. */
    suspend fun unplugDevice(deviceId: String) = sendCommand(
        "device_del",
        JSONObject().put("id", deviceId),
    )

    /** Hot-plugs a network adapter into a running VM. */
    suspend fun hotplugNic(driver: String = "virtio-net-pci", netId: String = "nethot0", deviceId: String = "nichot0"): Result<JSONObject> {
        val netAdd = sendCommand(
            "netdev_add",
            JSONObject().put("type", "user").put("id", netId),
        )
        if (netAdd.isFailure) return netAdd
        return sendCommand(
            "device_add",
            JSONObject().put("driver", driver).put("id", deviceId).put("netdev", netId),
        )
    }

    private fun readResponseLine(reader: BufferedReader): String {
        repeat(8) {
            val line = reader.readLine() ?: error("QMP connection closed")
            val json = runCatching { JSONObject(line) }.getOrNull()
            if (json != null && (json.has("return") || json.has("error"))) {
                return line
            }
        }
        error("Timed out waiting for QMP response")
    }
}
