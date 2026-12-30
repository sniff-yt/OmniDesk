package com.omnidesk.app.tv

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import android.provider.Settings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URL
import java.util.concurrent.ConcurrentHashMap

enum class TvPlatform(val label: String, val accentHex: Long) {
    GOOGLE_TV("Google TV / Android TV", 0xFF2563EB),
    SAMSUNG_TIZEN("Samsung Smart TV (Tizen)", 0xFF1E40AF),
    LG_WEBOS("LG Smart TV (webOS)", 0xFFBE123C),
    FIRE_TV("Amazon Fire TV", 0xFFEA580C),
    ROKU("Roku TV", 0xFF7C3AED),
    HISENSE_VIDAA("Hisense / VIDAA", 0xFF0D9488),
    APPLE_TV("Apple TV / AirPlay", 0xFF475569),
    DLNA_GENERIC("DLNA / Smart TV", 0xFF0284C7),
}

data class TvBrandGuide(
    val platform: TvPlatform,
    val title: String,
    val examples: String,
    val castMethod: String,
    val bestOmniDeskMode: String,
    val steps: List<String>,
)

data class DiscoveredTv(
    val id: String,
    val name: String,
    val ipAddress: String,
    val manufacturer: String,
    val modelName: String,
    val platform: TvPlatform,
    val discoverySource: String,
    val avTransportUrl: String? = null,
    val dialUrl: String? = null,
    val supportsTizenApi: Boolean = false,
    val supportsAdbPort: Boolean = false,
    val supportsRokuEcp: Boolean = false,
)

/**
 * Real LAN Smart TV discovery & casting helper covering Google TV / Android TV,
 * Samsung Smart TV (Tizen / Smart View), LG webOS, Fire TV, Roku, Hisense VIDAA,
 * Apple TV, and generic DLNA/UPnP/Miracast receivers.
 */
class TvDiscoveryManager(private val context: Context) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val nsdManager = context.getSystemService(Context.NSD_SERVICE) as? NsdManager
    private val wifiManager = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
    private val foundMap = ConcurrentHashMap<String, DiscoveredTv>()
    private val activeNsdListeners = mutableListOf<NsdManager.DiscoveryListener>()
    private var scanJob: Job? = null

    private val _scanning = MutableStateFlow(false)
    val scanning: StateFlow<Boolean> = _scanning.asStateFlow()

    private val _devices = MutableStateFlow<List<DiscoveredTv>>(emptyList())
    val devices: StateFlow<List<DiscoveredTv>> = _devices.asStateFlow()

    private val _statusMessage = MutableStateFlow("")
    val statusMessage: StateFlow<String> = _statusMessage.asStateFlow()

    fun startScan() {
        stopScan()
        foundMap.clear()
        _devices.value = emptyList()
        _scanning.value = true
        _statusMessage.value = "Scanning Wi-Fi via SSDP multicast & mDNS (Google TV, Samsung, LG, Roku, Fire TV)…"

        startNsdDiscovery()

        scanJob = scope.launch {
            val multicastLock = runCatching {
                wifiManager?.createMulticastLock("omnidesk_tv_ssdp")?.apply {
                    setReferenceCounted(false)
                    acquire()
                }
            }.getOrNull()

            try {
                runSsdpDiscovery()
            } finally {
                runCatching { multicastLock?.release() }
                kotlinx.coroutines.delay(1500)
                stopNsdDiscoveryOnly()
                _scanning.value = false
                val count = _devices.value.size
                _statusMessage.value = if (count > 0) {
                    "Found $count smart TV / cast receiver(s) on your Wi-Fi."
                } else {
                    "No SSDP/mDNS TVs responded. Try Manual IP, TV Browser (/tv), or System Cast."
                }
            }
        }
    }

    fun stopScan() {
        scanJob?.cancel()
        scanJob = null
        stopNsdDiscoveryOnly()
        _scanning.value = false
    }

    private fun startNsdDiscovery() {
        val mgr = nsdManager ?: return
        val serviceTypes = listOf(
            "_googlecast._tcp." to TvPlatform.GOOGLE_TV,
            "_androidtvremote2._tcp." to TvPlatform.GOOGLE_TV,
            "_dial-multiscreen-org._tcp." to TvPlatform.DLNA_GENERIC,
            "_airplay._tcp." to TvPlatform.APPLE_TV,
            "_adb-tls-connect._tcp." to TvPlatform.GOOGLE_TV,
        )
        serviceTypes.forEach { (type, defaultPlatform) ->
            val listener = object : NsdManager.DiscoveryListener {
                override fun onDiscoveryStarted(regType: String) {}
                override fun onDiscoveryStopped(serviceType: String) {}
                override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {}
                override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) {}
                override fun onServiceLost(service: NsdServiceInfo) {}
                override fun onServiceFound(service: NsdServiceInfo) {
                    runCatching {
                        @Suppress("DEPRECATION")
                        mgr.resolveService(service, object : NsdManager.ResolveListener {
                            override fun onResolveFailed(info: NsdServiceInfo, errorCode: Int) {}
                            override fun onServiceResolved(info: NsdServiceInfo) {
                                @Suppress("DEPRECATION")
                                val host = info.host?.hostAddress ?: return
                                val name = info.serviceName.orEmpty().ifBlank { host }
                                val platform = classifyPlatform(name, "", "", defaultPlatform)
                                recordTv(
                                    DiscoveredTv(
                                        id = host,
                                        name = name,
                                        ipAddress = host,
                                        manufacturer = platform.label,
                                        modelName = type.removeSuffix("."),
                                        platform = platform,
                                        discoverySource = "mDNS",
                                        supportsAdbPort = type.contains("adb"),
                                    ),
                                )
                            }
                        })
                    }
                }
            }
            val started = runCatching {
                mgr.discoverServices(type, NsdManager.PROTOCOL_DNS_SD, listener)
                true
            }.getOrDefault(false)
            if (started) activeNsdListeners.add(listener)
        }
    }

    private fun stopNsdDiscoveryOnly() {
        val mgr = nsdManager ?: return
        activeNsdListeners.forEach { listener ->
            runCatching { mgr.stopServiceDiscovery(listener) }
        }
        activeNsdListeners.clear()
    }

    private suspend fun runSsdpDiscovery() = withContext(Dispatchers.IO) {
        val targets = listOf(
            "ssdp:all",
            "urn:dial-multiscreen-org:service:dial:1",
            "urn:schemas-upnp-org:device:MediaRenderer:1",
            "urn:samsung.com:device:RemoteControlReceiver:1",
            "urn:lge-com:service:webos-second-screen:1",
            "roku:ecp",
        )
        runCatching {
            val socket = DatagramSocket()
            socket.soTimeout = 1400
            val group = InetAddress.getByName("239.255.255.250")
            for (st in targets) {
                val msg = buildString {
                    append("M-SEARCH * HTTP/1.1\r\n")
                    append("HOST: 239.255.255.250:1900\r\n")
                    append("MAN: \"ssdp:discover\"\r\n")
                    append("MX: 2\r\n")
                    append("ST: $st\r\n")
                    append("\r\n")
                }.toByteArray(Charsets.US_ASCII)
                runCatching {
                    socket.send(DatagramPacket(msg, msg.size, group, 1900))
                }
            }

            val deadline = System.currentTimeMillis() + 4200L
            val buf = ByteArray(4096)
            val seenLocations = mutableSetOf<String>()
            while (System.currentTimeMillis() < deadline) {
                try {
                    val packet = DatagramPacket(buf, buf.size)
                    socket.receive(packet)
                    val ip = packet.address.hostAddress ?: continue
                    val raw = String(packet.data, 0, packet.length, Charsets.UTF_8)
                    val location = parseHeader(raw, "LOCATION")
                    val server = parseHeader(raw, "SERVER")
                    val stHeader = parseHeader(raw, "ST")
                    if (location.isNotBlank() && seenLocations.add(location)) {
                        val tv = fetchDescriptionAndBuild(ip, location, server, stHeader)
                        recordTv(tv)
                    } else if (location.isBlank() && !foundMap.containsKey(ip)) {
                        val platform = classifyPlatform(server, server, stHeader, TvPlatform.DLNA_GENERIC)
                        recordTv(
                            DiscoveredTv(
                                id = ip,
                                name = "${platform.label} ($ip)",
                                ipAddress = ip,
                                manufacturer = platform.label,
                                modelName = server.take(40),
                                platform = platform,
                                discoverySource = "SSDP",
                            ),
                        )
                    }
                } catch (_: Exception) {
                    // Timeout tick, continue until deadline
                }
            }
            socket.close()
        }
    }

    private fun fetchDescriptionAndBuild(
        ip: String,
        location: String,
        serverHeader: String,
        stHeader: String,
    ): DiscoveredTv {
        var friendlyName = ""
        var manufacturer = ""
        var modelName = ""
        var avControlUrl: String? = null
        var dialUrl: String? = null

        runCatching {
            val conn = (URL(location).openConnection() as HttpURLConnection).apply {
                connectTimeout = 1800
                readTimeout = 2000
                requestMethod = "GET"
            }
            dialUrl = conn.getHeaderField("Application-URL")
            val xml = conn.inputStream.bufferedReader().readText()
            conn.disconnect()

            friendlyName = extractXmlTag(xml, "friendlyName")
            manufacturer = extractXmlTag(xml, "manufacturer")
            modelName = extractXmlTag(xml, "modelName")
            avControlUrl = extractAvTransportControlUrl(xml, location)
        }

        val platform = classifyPlatform(friendlyName, "$manufacturer $serverHeader", "$modelName $stHeader", TvPlatform.DLNA_GENERIC)
        return DiscoveredTv(
            id = ip,
            name = friendlyName.ifBlank { "${platform.label} ($ip)" },
            ipAddress = ip,
            manufacturer = manufacturer.ifBlank { platform.label },
            modelName = modelName.ifBlank { serverHeader.take(36) },
            platform = platform,
            discoverySource = "SSDP",
            avTransportUrl = avControlUrl,
            dialUrl = dialUrl,
            supportsTizenApi = isPortOpen(ip, 8001, 250) || isPortOpen(ip, 8002, 250),
            supportsRokuEcp = isPortOpen(ip, 8060, 200),
            supportsAdbPort = isPortOpen(ip, 5555, 200),
        )
    }

    suspend fun probeManualIp(rawIp: String): DiscoveredTv? = withContext(Dispatchers.IO) {
        val ip = rawIp.trim()
        if (ip.isBlank()) return@withContext null
        val tizen = isPortOpen(ip, 8001, 450) || isPortOpen(ip, 8002, 450)
        val dial = isPortOpen(ip, 8008, 450)
        val roku = isPortOpen(ip, 8060, 450)
        val adb = isPortOpen(ip, 5555, 450)
        val webos = isPortOpen(ip, 3000, 450) || isPortOpen(ip, 3001, 450)
        val airplay = isPortOpen(ip, 7000, 450)

        var friendly = ""
        if (tizen) {
            runCatching {
                val conn = (URL("http://$ip:8001/api/v2/").openConnection() as HttpURLConnection).apply {
                    connectTimeout = 1000
                    readTimeout = 1200
                }
                val body = conn.inputStream.bufferedReader().readText()
                conn.disconnect()
                val match = Regex("\"name\"\\s*:\\s*\"([^\"]+)\"").find(body)
                friendly = match?.groupValues?.getOrNull(1).orEmpty()
            }
        }
        if (roku && friendly.isBlank()) {
            runCatching {
                val conn = (URL("http://$ip:8060/query/device-info").openConnection() as HttpURLConnection).apply {
                    connectTimeout = 1000
                    readTimeout = 1200
                }
                val xml = conn.inputStream.bufferedReader().readText()
                conn.disconnect()
                friendly = extractXmlTag(xml, "user-device-name").ifBlank { extractXmlTag(xml, "model-name") }
            }
        }

        val platform = when {
            tizen -> TvPlatform.SAMSUNG_TIZEN
            webos -> TvPlatform.LG_WEBOS
            roku -> TvPlatform.ROKU
            dial || adb -> TvPlatform.GOOGLE_TV
            airplay -> TvPlatform.APPLE_TV
            else -> TvPlatform.DLNA_GENERIC
        }
        val tv = DiscoveredTv(
            id = ip,
            name = friendly.ifBlank { "${platform.label} ($ip)" },
            ipAddress = ip,
            manufacturer = platform.label,
            modelName = buildList {
                if (tizen) add("Tizen:8001")
                if (dial) add("DIAL/Cast:8008")
                if (webos) add("webOS:3000")
                if (roku) add("ECP:8060")
                if (adb) add("ADB:5555")
            }.joinToString(" · ").ifBlank { "Manual IP" },
            platform = platform,
            discoverySource = "Manual",
            dialUrl = if (dial) "http://$ip:8008/apps/" else null,
            supportsTizenApi = tizen,
            supportsAdbPort = adb,
            supportsRokuEcp = roku,
        )
        recordTv(tv)
        _statusMessage.value = "Probed $ip → ${tv.name}"
        tv
    }

    /**
     * Real UPnP/DLNA SOAP cast of the current OmniDesk JPEG snapshot URL onto compatible smart TVs.
     */
    suspend fun sendDlnaFrame(tv: DiscoveredTv, imageUrl: String): Pair<Boolean, String> = withContext(Dispatchers.IO) {
        val controlUrl = tv.avTransportUrl
            ?: return@withContext false to "This TV didn't advertise DLNA AVTransport. Use TV Browser (/tv) or Smart View / Cast."
        val safeUrl = imageUrl.replace("&", "&amp;")
        val setUriBody = """
            <?xml version="1.0" encoding="utf-8"?>
            <s:Envelope xmlns:s="http://schemas.xmlsoap.org/soap/envelope/" s:encodingStyle="http://schemas.xmlsoap.org/soap/encoding/">
              <s:Body>
                <u:SetAVTransportURI xmlns:u="urn:schemas-upnp-org:service:AVTransport:1">
                  <InstanceID>0</InstanceID>
                  <CurrentURI>$safeUrl</CurrentURI>
                  <CurrentURIMetaData></CurrentURIMetaData>
                </u:SetAVTransportURI>
              </s:Body>
            </s:Envelope>
        """.trimIndent()

        val playBody = """
            <?xml version="1.0" encoding="utf-8"?>
            <s:Envelope xmlns:s="http://schemas.xmlsoap.org/soap/envelope/" s:encodingStyle="http://schemas.xmlsoap.org/soap/encoding/">
              <s:Body>
                <u:Play xmlns:u="urn:schemas-upnp-org:service:AVTransport:1">
                  <InstanceID>0</InstanceID>
                  <Speed>1</Speed>
                </u:Play>
              </s:Body>
            </s:Envelope>
        """.trimIndent()

        val setOk = postSoap(controlUrl, "urn:schemas-upnp-org:service:AVTransport:1#SetAVTransportURI", setUriBody)
        if (!setOk) {
            return@withContext false to "TV rejected DLNA frame (ensure phone LAN server is running)."
        }
        postSoap(controlUrl, "urn:schemas-upnp-org:service:AVTransport:1#Play", playBody)
        true to "Sent live OmniDesk frame to ${tv.name} via DLNA."
    }

    private fun postSoap(urlStr: String, soapAction: String, body: String): Boolean = runCatching {
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 2500
            readTimeout = 3000
            doOutput = true
            setRequestProperty("Content-Type", "text/xml; charset=\"utf-8\"")
            setRequestProperty("SOAPACTION", "\"$soapAction\"")
        }
        conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
        val code = conn.responseCode
        conn.disconnect()
        code in 200..299
    }.getOrDefault(false)

    private fun recordTv(tv: DiscoveredTv) {
        val existing = foundMap[tv.ipAddress]
        val merged = if (existing == null) {
            tv
        } else {
            existing.copy(
                name = if (tv.name.length > existing.name.length || existing.name.contains(existing.ipAddress)) tv.name else existing.name,
                avTransportUrl = tv.avTransportUrl ?: existing.avTransportUrl,
                dialUrl = tv.dialUrl ?: existing.dialUrl,
                platform = if (existing.platform == TvPlatform.DLNA_GENERIC) tv.platform else existing.platform,
                supportsTizenApi = existing.supportsTizenApi || tv.supportsTizenApi,
                supportsAdbPort = existing.supportsAdbPort || tv.supportsAdbPort,
                supportsRokuEcp = existing.supportsRokuEcp || tv.supportsRokuEcp,
            )
        }
        foundMap[tv.ipAddress] = merged
        _devices.value = foundMap.values.sortedBy { it.name.lowercase() }
    }

    private fun isPortOpen(ip: String, port: Int, timeoutMs: Int): Boolean = runCatching {
        Socket().use { s ->
            s.connect(InetSocketAddress(ip, port), timeoutMs)
            true
        }
    }.getOrDefault(false)

    private fun parseHeader(raw: String, key: String): String {
        val prefix = "$key:"
        return raw.lineSequence()
            .firstOrNull { it.trimStart().startsWith(prefix, ignoreCase = true) }
            ?.substringAfter(":")
            ?.trim()
            .orEmpty()
    }

    private fun extractXmlTag(xml: String, tag: String): String {
        val regex = Regex("<$tag[^>]*>(.*?)</$tag>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
        return regex.find(xml)?.groupValues?.getOrNull(1)?.trim().orEmpty()
    }

    private fun extractAvTransportControlUrl(xml: String, baseUrl: String): String? {
        val serviceRegex = Regex("<service>(.*?)</service>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
        for (match in serviceRegex.findAll(xml)) {
            val block = match.groupValues[1]
            if (block.contains("AVTransport", ignoreCase = true)) {
                val ctrl = extractXmlTag(block, "controlURL")
                if (ctrl.isNotBlank()) {
                    return runCatching { URL(URL(baseUrl), ctrl).toString() }.getOrNull()
                }
            }
        }
        return null
    }

    companion object {
        internal fun classifyPlatform(
            name: String,
            vendor: String,
            modelOrService: String,
            fallback: TvPlatform,
        ): TvPlatform {
            val hay = "$name $vendor $modelOrService".lowercase()
            return when {
                hay.contains("samsung") || hay.contains("tizen") || hay.contains("smart view") -> TvPlatform.SAMSUNG_TIZEN
                hay.contains("lg ") || hay.contains("webos") || hay.contains("lge") -> TvPlatform.LG_WEBOS
                hay.contains("roku") -> TvPlatform.ROKU
                hay.contains("firetv") || hay.contains("fire tv") || hay.contains("amazon") || hay.contains("aft") -> TvPlatform.FIRE_TV
                hay.contains("hisense") || hay.contains("vidaa") -> TvPlatform.HISENSE_VIDAA
                hay.contains("apple") || hay.contains("airplay") -> TvPlatform.APPLE_TV
                hay.contains("chromecast") || hay.contains("google tv") || hay.contains("android tv") ||
                    hay.contains("bravia") || hay.contains("shield") || hay.contains("googlecast") ||
                    hay.contains("androidtv") || hay.contains("tcl") || hay.contains("mitv") -> TvPlatform.GOOGLE_TV
                else -> fallback
            }
        }

        val tvBrandGuides: List<TvBrandGuide> = listOf(
            TvBrandGuide(
                platform = TvPlatform.GOOGLE_TV,
                title = "Google TV / Android TV / Chromecast",
                examples = "Sony Bravia, TCL, Hisense Google TV, Xiaomi/Mi TV, OnePlus TV, Philips, Nvidia Shield",
                castMethod = "System Cast (Google Cast) or Miracast",
                bestOmniDeskMode = "Cast Screen + Launch DeX, OR open /tv in TV Bro / Chrome",
                steps = listOf(
                    "Option A (Lowest Latency): Tap 'Open Wireless Cast' below, select your Google TV, then tap Launch DeX on your phone for full-screen desktop output.",
                    "Option B (Independent Display / No Cast lag): Start OmniDesk Wi-Fi Receiver and open http://<phone-ip>:8080/tv on the TV browser (TV Bro or Chrome).",
                    "Use your TV remote D-pad arrows + OK button to move the pointer and click right inside /tv.",
                    "Power-user option: enable Wireless Debugging on Google TV and connect via adb connect <tv-ip>:5555.",
                ),
            ),
            TvBrandGuide(
                platform = TvPlatform.SAMSUNG_TIZEN,
                title = "Samsung Smart TV (Tizen)",
                examples = "Crystal UHD, QLED, Neo QLED, OLED, The Frame, M5/M7/M8 Smart Monitors",
                castMethod = "Smart View / Miracast + Wireless DeX",
                bestOmniDeskMode = "Smart View / Wireless DeX, OR Samsung Internet Browser → /tv",
                steps = listOf(
                    "On Galaxy phones: tap 'Smart View / Cast' below to connect wirelessly to your Samsung TV.",
                    "On Vivo, Oppo, Xiaomi, Redmi, Poco, Motorola: use Miracast / Wireless Display if supported, OR start OmniDesk Wi-Fi Receiver.",
                    "Open Samsung TV's built-in 'Internet' browser and navigate to http://<phone-ip>:8080/tv (or scan the QR code).",
                    "You can also tap 'Send Frame (DLNA)' on discovered Samsung TVs for instant snapshot testing.",
                ),
            ),
            TvBrandGuide(
                platform = TvPlatform.LG_WEBOS,
                title = "LG Smart TV (webOS)",
                examples = "LG OLED C/G/B series, QNED, NanoCell, UHD ThinQ",
                castMethod = "Screen Share (Miracast) + webOS Browser",
                bestOmniDeskMode = "Miracast Screen Share OR webOS Browser → /tv",
                steps = listOf(
                    "Enable Screen Share / Miracast on LG TV, or open the LG webOS Web Browser.",
                    "Navigate to http://<phone-ip>:8080/tv and press the red/fullscreen button (Magic Remote pointer clicks directly!).",
                    "Magic Remote + Bluetooth keyboard/mouse paired to your phone works smoothly.",
                ),
            ),
            TvBrandGuide(
                platform = TvPlatform.FIRE_TV,
                title = "Amazon Fire TV / Fire Stick",
                examples = "Fire TV Stick 4K/Max, Fire TV Cube, Toshiba/Insignia Fire TV",
                castMethod = "Display Mirroring (Miracast) + Silk Browser",
                bestOmniDeskMode = "Hold Home → Mirroring, OR Silk Browser → /tv",
                steps = listOf(
                    "Hold Home on your Fire TV remote → select 'Mirroring', then tap 'Open Wireless Cast' on your phone.",
                    "Or open Amazon Silk Browser on Fire TV and go to http://<phone-ip>:8080/tv for independent desktop streaming.",
                ),
            ),
            TvBrandGuide(
                platform = TvPlatform.ROKU,
                title = "Roku TV / Streaming Stick",
                examples = "TCL Roku, Hisense Roku, Roku Ultra / Express",
                castMethod = "Roku Screen Mirroring (Miracast) + DLNA",
                bestOmniDeskMode = "Miracast Screen Mirroring (Settings → System → Screen mirroring)",
                steps = listOf(
                    "On Roku: Settings → System → Screen mirroring → Always allow.",
                    "Tap 'Open Wireless Cast' on your Android phone and pick your Roku device.",
                    "Use 'Send Frame (DLNA)' if Roku Media Player is open for LAN connectivity checks.",
                ),
            ),
            TvBrandGuide(
                platform = TvPlatform.HISENSE_VIDAA,
                title = "Hisense / Toshiba VIDAA & Other Smart TVs",
                examples = "VIDAA OS, Mi PatchWall, OnePlus TV, Realme TV, Vu, Thomson, Kodak",
                castMethod = "Miracast / Anyview Cast + Built-in Browser",
                bestOmniDeskMode = "Anyview Cast / Miracast OR TV Browser → /tv",
                steps = listOf(
                    "Open 'Anyview Cast' or 'Miracast' on the TV and pair from your phone's Wireless Cast panel.",
                    "No Miracast on your phone? Start OmniDesk Wi-Fi Receiver and open http://<phone-ip>:8080/tv in the TV browser.",
                ),
            ),
            TvBrandGuide(
                platform = TvPlatform.APPLE_TV,
                title = "Apple TV / AirPlay TVs",
                examples = "Apple TV HD/4K, AirPlay 2 TVs",
                castMethod = "AirPlay is proprietary (no native Android AirPlay sender)",
                bestOmniDeskMode = "Use a DLNA/Browser app on Apple TV → /tv",
                steps = listOf(
                    "Android does not ship native AirPlay output, so use a free browser/Cast receiver app or an external HDMI hub.",
                    "Any device on the same Wi-Fi running a web browser can open http://<phone-ip>:8080/tv immediately.",
                ),
            ),
        )

        /**
         * Launches the best wireless cast / Smart View / Miracast system screen for the current OEM.
         */
        fun openSystemWirelessCast(context: Context): Boolean {
            val candidates = listOf(
                // Samsung Smart View / Wireless DeX
                Intent().setComponent(ComponentName("com.samsung.android.smartmirroring", "com.samsung.android.smartmirroring.CastingDialog")),
                Intent("android.settings.WIFI_DISPLAY_SETTINGS"),
                Intent(Settings.ACTION_CAST_SETTINGS),
                Intent("com.android.settings.WIFI_DISPLAY_SETTINGS"),
                Intent(Settings.ACTION_DISPLAY_SETTINGS),
            )
            for (intent in candidates) {
                val ok = runCatching {
                    intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    context.startActivity(intent)
                    true
                }.getOrDefault(false)
                if (ok) return true
            }
            return false
        }
    }
}
