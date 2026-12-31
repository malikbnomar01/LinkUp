package com.example.data.cast

import android.util.Xml
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import org.xmlpull.v1.XmlPullParser
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.StringReader
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketTimeoutException
import java.net.URI

/**
 * Real UPnP/DLNA MediaRenderer discovery (SSDP) and SOAP control client (AVTransport &
 * RenderingControl). Uses a bounded Socket-based HTTP/1.1 client restricted strictly to
 * private/link-local LAN IPv4 addresses so Android 9+ cleartext restrictions do not block
 * local Smart TV control while keeping external internet strictly HTTPS-only.
 */
class DlnaDiscoveryAndClient(
    private val allowLoopbackForTesting: Boolean = false
) {
    data class DlnaTransportInfo(
        val state: String,
        val status: String
    ) {
        val isPlaying: Boolean get() = state.equals("PLAYING", ignoreCase = true)
        val isTransitioning: Boolean get() = state.equals("TRANSITIONING", ignoreCase = true)
        val isPaused: Boolean get() = state.equals("PAUSED_PLAYBACK", ignoreCase = true)
        val isStopped: Boolean
            get() = state.equals("STOPPED", ignoreCase = true) ||
                state.equals("NO_MEDIA_PRESENT", ignoreCase = true)
        val hasError: Boolean get() = status.equals("ERROR_OCCURRED", ignoreCase = true)
    }

    data class DlnaPositionInfo(
        val positionMs: Long,
        val durationMs: Long
    )

    data class ParsedDeviceDescription(
        val friendlyName: String,
        val modelName: String,
        val manufacturer: String,
        val udn: String?,
        val avTransportControlUrl: String?,
        val avTransportServiceType: String,
        val renderingControlUrl: String?,
        val renderingServiceType: String
    )

    suspend fun discoverRenderers(
        timeoutMs: Int = DEFAULT_DISCOVERY_TIMEOUT_MS,
        onDeviceFound: (CastDevice) -> Unit
    ) = withContext(Dispatchers.IO) {
        val seenLocations = HashSet<String>()
        var socket: DatagramSocket? = null
        try {
            socket = DatagramSocket().apply {
                reuseAddress = true
                broadcast = true
                soTimeout = 750
            }
            val multicastAddr = InetAddress.getByName(SSDP_ADDRESS)
            val targets = listOf(
                "urn:schemas-upnp-org:device:MediaRenderer:1",
                "urn:schemas-upnp-org:service:AVTransport:1"
            )
            // Send two bursts for UDP reliability over congested Wi-Fi
            repeat(2) {
                for (st in targets) {
                    if (!currentCoroutineContext().isActive) return@withContext
                    val payload = buildMSearchPayload(st).toByteArray(Charsets.US_ASCII)
                    val pkt = DatagramPacket(payload, payload.size, multicastAddr, SSDP_PORT)
                    runCatching { socket.send(pkt) }
                }
            }

            val deadline = System.currentTimeMillis() + timeoutMs
            val buf = ByteArray(4096)
            while (currentCoroutineContext().isActive && System.currentTimeMillis() < deadline) {
                val packet = DatagramPacket(buf, buf.size)
                try {
                    socket.receive(packet)
                } catch (_: SocketTimeoutException) {
                    continue
                } catch (_: IOException) {
                    break
                }
                val response = String(packet.data, packet.offset, packet.length, Charsets.UTF_8)
                val headers = parseSsdpHeaders(response)
                val location = headers["location"] ?: continue
                if (!seenLocations.add(location)) continue
                val device = fetchAndParseDevice(location, headers["usn"]) ?: continue
                onDeviceFound(device)
            }
        } catch (_: Exception) {
        } finally {
            runCatching { socket?.close() }
        }
    }

    internal fun fetchAndParseDevice(locationUrl: String, usn: String? = null): CastDevice? {
        val uri = runCatching { URI(locationUrl) }.getOrNull() ?: return null
        if (!uri.scheme.equals("http", ignoreCase = true)) return null
        val host = uri.host ?: return null
        if (!isAllowedLanHost(host)) return null
        val port = if (uri.port > 0) uri.port else 80

        val httpResp = lanHttpRequest("GET", locationUrl, emptyMap(), null).getOrNull() ?: return null
        if (httpResp.statusCode !in 200..299 || httpResp.body.isBlank()) return null

        val desc = parseDeviceDescriptionXml(httpResp.body, locationUrl) ?: return null
        val controlUrl = desc.avTransportControlUrl ?: return null
        val stableId = "dlna:${(desc.udn ?: usn ?: "$host:$port").lowercase()}"
        val displayType = desc.modelName.ifBlank {
            desc.manufacturer.ifBlank { "DLNA Media Renderer" }
        }

        return CastDevice(
            id = stableId,
            name = desc.friendlyName.ifBlank { host },
            deviceType = displayType,
            protocol = CastProtocol.DLNA,
            description = host,
            status = CastConnectionStatus.AVAILABLE,
            hostAddress = host,
            port = port,
            supportsRemoteControls = true,
            isMediaRouterRoute = false,
            avTransportControlUrl = controlUrl,
            renderingControlUrl = desc.renderingControlUrl,
            avTransportServiceType = desc.avTransportServiceType,
            renderingServiceType = desc.renderingServiceType,
            descriptionUrl = locationUrl
        )
    }

    suspend fun getTransportInfo(device: CastDevice): Result<DlnaTransportInfo> =
        withContext(Dispatchers.IO) {
            val url = device.avTransportControlUrl
                ?: return@withContext Result.failure(IllegalStateException("Missing AVTransport control URL"))
            val serviceType = device.avTransportServiceType
            val body = """<InstanceID>0</InstanceID>"""
            sendSoap(url, serviceType, "GetTransportInfo", body).mapCatching { xml ->
                val state = extractXmlTagValue(xml, "CurrentTransportState").orEmpty()
                val status = extractXmlTagValue(xml, "CurrentTransportStatus").orEmpty()
                if (state.isBlank()) error("Receiver returned empty transport state")
                DlnaTransportInfo(state = state, status = status)
            }
        }

    suspend fun getPositionInfo(device: CastDevice): Result<DlnaPositionInfo> =
        withContext(Dispatchers.IO) {
            val url = device.avTransportControlUrl
                ?: return@withContext Result.failure(IllegalStateException("Missing AVTransport control URL"))
            val body = """<InstanceID>0</InstanceID>"""
            sendSoap(url, device.avTransportServiceType, "GetPositionInfo", body).map { xml ->
                val rel = extractXmlTagValue(xml, "RelTime")
                val dur = extractXmlTagValue(xml, "TrackDuration")
                DlnaPositionInfo(
                    positionMs = parseDlnaTimeMs(rel),
                    durationMs = parseDlnaTimeMs(dur)
                )
            }
        }

    suspend fun setAvTransportUri(
        device: CastDevice,
        mediaUrl: String,
        item: CastMediaItem
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val url = device.avTransportControlUrl
            ?: return@withContext Result.failure(IllegalStateException("Missing AVTransport control URL"))
        val didl = buildDidlLiteMetadata(mediaUrl, item)
        val body = buildString {
            append("<InstanceID>0</InstanceID>")
            append("<CurrentURI>").append(escapeXml(mediaUrl)).append("</CurrentURI>")
            append("<CurrentURIMetaData>").append(escapeXml(didl)).append("</CurrentURIMetaData>")
        }
        sendSoap(url, device.avTransportServiceType, "SetAVTransportURI", body).map { }
    }

    suspend fun play(device: CastDevice): Result<Unit> = withContext(Dispatchers.IO) {
        val url = device.avTransportControlUrl
            ?: return@withContext Result.failure(IllegalStateException("Missing AVTransport control URL"))
        sendSoap(url, device.avTransportServiceType, "Play", "<InstanceID>0</InstanceID><Speed>1</Speed>").map { }
    }

    suspend fun pause(device: CastDevice): Result<Unit> = withContext(Dispatchers.IO) {
        val url = device.avTransportControlUrl
            ?: return@withContext Result.failure(IllegalStateException("Missing AVTransport control URL"))
        sendSoap(url, device.avTransportServiceType, "Pause", "<InstanceID>0</InstanceID>").map { }
    }

    suspend fun stop(device: CastDevice): Result<Unit> = withContext(Dispatchers.IO) {
        val url = device.avTransportControlUrl
            ?: return@withContext Result.failure(IllegalStateException("Missing AVTransport control URL"))
        sendSoap(url, device.avTransportServiceType, "Stop", "<InstanceID>0</InstanceID>").map { }
    }

    suspend fun seek(device: CastDevice, positionMs: Long): Result<Unit> = withContext(Dispatchers.IO) {
        val url = device.avTransportControlUrl
            ?: return@withContext Result.failure(IllegalStateException("Missing AVTransport control URL"))
        val target = formatDlnaTime(positionMs.coerceAtLeast(0L))
        val body = "<InstanceID>0</InstanceID><Unit>REL_TIME</Unit><Target>$target</Target>"
        sendSoap(url, device.avTransportServiceType, "Seek", body).map { }
    }

    suspend fun getVolume(device: CastDevice): Result<Float> = withContext(Dispatchers.IO) {
        val url = device.renderingControlUrl
            ?: return@withContext Result.failure(IllegalStateException("Missing RenderingControl URL"))
        val body = "<InstanceID>0</InstanceID><Channel>Master</Channel>"
        sendSoap(url, device.renderingServiceType, "GetVolume", body).mapCatching { xml ->
            val v = extractXmlTagValue(xml, "CurrentVolume")?.toIntOrNull()
                ?: error("Receiver returned invalid volume")
            (v / 100f).coerceIn(0f, 1f)
        }
    }

    suspend fun setVolume(device: CastDevice, volume: Float): Result<Unit> = withContext(Dispatchers.IO) {
        val url = device.renderingControlUrl
            ?: return@withContext Result.failure(IllegalStateException("Missing RenderingControl URL"))
        val intVol = (volume.coerceIn(0f, 1f) * 100f).toInt()
        val body = "<InstanceID>0</InstanceID><Channel>Master</Channel><DesiredVolume>$intVol</DesiredVolume>"
        sendSoap(url, device.renderingServiceType, "SetVolume", body).map { }
    }

    suspend fun getMute(device: CastDevice): Result<Boolean> = withContext(Dispatchers.IO) {
        val url = device.renderingControlUrl
            ?: return@withContext Result.failure(IllegalStateException("Missing RenderingControl URL"))
        val body = "<InstanceID>0</InstanceID><Channel>Master</Channel>"
        sendSoap(url, device.renderingServiceType, "GetMute", body).map { xml ->
            val raw = extractXmlTagValue(xml, "CurrentMute").orEmpty()
            raw == "1" || raw.equals("true", ignoreCase = true)
        }
    }

    suspend fun setMute(device: CastDevice, muted: Boolean): Result<Unit> = withContext(Dispatchers.IO) {
        val url = device.renderingControlUrl
            ?: return@withContext Result.failure(IllegalStateException("Missing RenderingControl URL"))
        val flag = if (muted) "1" else "0"
        val body = "<InstanceID>0</InstanceID><Channel>Master</Channel><DesiredMute>$flag</DesiredMute>"
        sendSoap(url, device.renderingServiceType, "SetMute", body).map { }
    }

    private fun sendSoap(
        controlUrl: String,
        serviceType: String,
        action: String,
        innerXml: String
    ): Result<String> {
        val envelope = """<?xml version="1.0" encoding="utf-8"?>""" +
            """<s:Envelope xmlns:s="http://schemas.xmlsoap.org/soap/envelope/" s:encodingStyle="http://schemas.xmlsoap.org/soap/encoding/">""" +
            """<s:Body><u:$action xmlns:u="$serviceType">$innerXml</u:$action></s:Body></s:Envelope>"""
        val headers = mapOf(
            "Content-Type" to """text/xml; charset="utf-8"""",
            "SOAPACTION" to """"$serviceType#$action""""
        )
        return lanHttpRequest("POST", controlUrl, headers, envelope).mapCatching { resp ->
            if (resp.statusCode !in 200..299) {
                val fault = extractXmlTagValue(resp.body, "errorDescription")
                    ?: extractXmlTagValue(resp.body, "faultstring")
                    ?: "HTTP ${resp.statusCode}"
                throw IOException("$action failed: $fault")
            }
            resp.body
        }
    }

    private data class HttpResponse(val statusCode: Int, val body: String)

    private fun lanHttpRequest(
        method: String,
        urlString: String,
        headers: Map<String, String>,
        body: String?
    ): Result<HttpResponse> = runCatching {
        val uri = URI(urlString)
        require(uri.scheme.equals("http", ignoreCase = true)) { "Only LAN HTTP is supported for DLNA" }
        val host = uri.host ?: error("Missing host")
        require(isAllowedLanHost(host)) { "Refusing non-LAN host: $host" }
        val port = if (uri.port > 0) uri.port else 80
        val path = buildString {
            append(uri.rawPath?.ifBlank { "/" } ?: "/")
            if (!uri.rawQuery.isNullOrBlank()) append("?").append(uri.rawQuery)
        }
        val bodyBytes = body?.toByteArray(Charsets.UTF_8) ?: ByteArray(0)
        val hostHeader = if (port == 80) host else "$host:$port"

        Socket().use { socket ->
            socket.connect(InetSocketAddress(host, port), HTTP_CONNECT_TIMEOUT_MS)
            socket.soTimeout = HTTP_READ_TIMEOUT_MS

            val req = buildString {
                append("$method $path HTTP/1.1\r\n")
                append("Host: $hostHeader\r\n")
                append("Connection: close\r\n")
                headers.forEach { (k, v) -> append("$k: $v\r\n") }
                if (bodyBytes.isNotEmpty()) {
                    append("Content-Length: ${bodyBytes.size}\r\n")
                }
                append("\r\n")
            }
            val out = socket.getOutputStream()
            out.write(req.toByteArray(Charsets.US_ASCII))
            if (bodyBytes.isNotEmpty()) out.write(bodyBytes)
            out.flush()

            val input = socket.getInputStream()
            val headerBytes = ByteArrayOutputStream()
            var state = 0
            while (headerBytes.size() < MAX_RESPONSE_HEADER_BYTES) {
                val b = input.read()
                if (b == -1) break
                headerBytes.write(b)
                state = when {
                    b == '\r'.code && (state == 0 || state == 2) -> state + 1
                    b == '\n'.code && (state == 1 || state == 3) -> state + 1
                    else -> 0
                }
                if (state == 4) break
            }
            val headerText = headerBytes.toString(Charsets.US_ASCII.name())
            val statusLine = headerText.lineSequence().firstOrNull() ?: error("Empty HTTP response")
            val statusCode = statusLine.split(" ").getOrNull(1)?.toIntOrNull()
                ?: error("Malformed HTTP status line: $statusLine")
            val isChunked = headerText.lineSequence().any {
                it.startsWith("transfer-encoding:", ignoreCase = true) && it.contains("chunked", ignoreCase = true)
            }
            val rawBody = readBounded(input, MAX_RESPONSE_BODY_BYTES)
            val decoded = if (isChunked) decodeChunked(rawBody) else rawBody
            HttpResponse(statusCode, String(decoded, Charsets.UTF_8))
        }
    }

    private fun readBounded(input: java.io.InputStream, maxBytes: Int): ByteArray {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(4096)
        while (out.size() < maxBytes) {
            val toRead = minOf(buf.size, maxBytes - out.size())
            val read = input.read(buf, 0, toRead)
            if (read <= 0) break
            out.write(buf, 0, read)
        }
        return out.toByteArray()
    }

    private fun decodeChunked(data: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        var pos = 0
        while (pos < data.size) {
            var lineEnd = pos
            while (lineEnd + 1 < data.size && !(data[lineEnd] == '\r'.code.toByte() && data[lineEnd + 1] == '\n'.code.toByte())) {
                lineEnd++
            }
            if (lineEnd + 1 >= data.size) break
            val sizeHex = String(data, pos, lineEnd - pos, Charsets.US_ASCII).substringBefore(';').trim()
            val chunkSize = sizeHex.toIntOrNull(16) ?: break
            pos = lineEnd + 2
            if (chunkSize == 0) break
            val avail = minOf(chunkSize, data.size - pos)
            if (avail <= 0) break
            out.write(data, pos, avail)
            pos += chunkSize + 2
        }
        return out.toByteArray()
    }

    internal fun isAllowedLanHost(host: String): Boolean {
        val addr = runCatching { InetAddress.getByName(host) }.getOrNull() ?: return false
        if (addr !is Inet4Address) return false
        if (addr.isLoopbackAddress) return allowLoopbackForTesting
        return addr.isSiteLocalAddress || addr.isLinkLocalAddress
    }

    internal fun parseSsdpHeaders(response: String): Map<String, String> {
        val map = HashMap<String, String>()
        response.lineSequence().drop(1).forEach { line ->
            val idx = line.indexOf(':')
            if (idx > 0) {
                map[line.substring(0, idx).trim().lowercase()] = line.substring(idx + 1).trim()
            }
        }
        return map
    }

    internal fun parseDeviceDescriptionXml(xml: String, baseUrl: String): ParsedDeviceDescription? {
        return runCatching {
            val parser = Xml.newPullParser()
            parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
            parser.setInput(StringReader(xml))

            var friendlyName = ""
            var modelName = ""
            var manufacturer = ""
            var udn: String? = null

            var inService = false
            var currentTag = ""
            var currentServiceType = ""
            var currentControlUrl = ""

            var avTransportControlUrl: String? = null
            var avTransportServiceType = "urn:schemas-upnp-org:service:AVTransport:1"
            var renderingControlUrl: String? = null
            var renderingServiceType = "urn:schemas-upnp-org:service:RenderingControl:1"

            var event = parser.eventType
            while (event != XmlPullParser.END_DOCUMENT) {
                when (event) {
                    XmlPullParser.START_TAG -> {
                        val tag = parser.name.substringAfter(':').lowercase()
                        currentTag = tag
                        if (tag == "service") {
                            inService = true
                            currentServiceType = ""
                            currentControlUrl = ""
                        }
                    }

                    XmlPullParser.TEXT -> {
                        val text = parser.text?.trim().orEmpty()
                        if (text.isNotEmpty()) {
                            if (inService) {
                                when (currentTag) {
                                    "servicetype" -> currentServiceType = text
                                    "controlurl" -> currentControlUrl = text
                                }
                            } else {
                                when (currentTag) {
                                    "friendlyname" -> if (friendlyName.isBlank()) friendlyName = text
                                    "modelname" -> if (modelName.isBlank()) modelName = text
                                    "manufacturer" -> if (manufacturer.isBlank()) manufacturer = text
                                    "udn" -> if (udn == null) udn = text
                                }
                            }
                        }
                    }

                    XmlPullParser.END_TAG -> {
                        val tag = parser.name.substringAfter(':').lowercase()
                        if (tag == "service" && inService) {
                            val resolved = resolveUrl(baseUrl, currentControlUrl)
                            if (resolved != null) {
                                if (currentServiceType.contains("AVTransport", ignoreCase = true) &&
                                    avTransportControlUrl == null
                                ) {
                                    avTransportControlUrl = resolved
                                    avTransportServiceType = currentServiceType
                                } else if (currentServiceType.contains("RenderingControl", ignoreCase = true) &&
                                    renderingControlUrl == null
                                ) {
                                    renderingControlUrl = resolved
                                    renderingServiceType = currentServiceType
                                }
                            }
                            inService = false
                        }
                        currentTag = ""
                    }
                }
                event = parser.next()
            }

            ParsedDeviceDescription(
                friendlyName = friendlyName,
                modelName = modelName,
                manufacturer = manufacturer,
                udn = udn,
                avTransportControlUrl = avTransportControlUrl,
                avTransportServiceType = avTransportServiceType,
                renderingControlUrl = renderingControlUrl,
                renderingServiceType = renderingServiceType
            )
        }.getOrNull()
    }

    internal fun buildDidlLiteMetadata(mediaUrl: String, item: CastMediaItem): String {
        val mime = item.mimeType.ifBlank { CastMediaItem.inferMimeType(item.extension, item.kind) }
        val upnpClass = when (item.kind) {
            CastMediaKind.VIDEO -> "object.item.videoItem"
            CastMediaKind.MUSIC -> "object.item.audioItem.musicTrack"
            CastMediaKind.PICTURE -> "object.item.imageItem.photo"
        }
        val dlnaFlags = if (item.kind == CastMediaKind.PICTURE) {
            "DLNA.ORG_OP=00;DLNA.ORG_CI=0;DLNA.ORG_FLAGS=00D00000000000000000000000000000"
        } else {
            "DLNA.ORG_OP=01;DLNA.ORG_CI=0;DLNA.ORG_FLAGS=01700000000000000000000000000000"
        }
        val resAttrs = buildString {
            append("""protocolInfo="http-get:*:${escapeXml(mime)}:$dlnaFlags"""")
            if (item.sizeBytes > 0L) append(""" size="${item.sizeBytes}"""")
            if (item.kind != CastMediaKind.PICTURE && item.durationMs > 0L) {
                append(""" duration="${formatDlnaTime(item.durationMs)}"""")
            }
        }
        val artist = if (item.kind == CastMediaKind.MUSIC && item.subtitle.isNotBlank()) {
            item.subtitle.substringBefore(" • ").trim()
        } else ""
        return buildString {
            append("""<DIDL-Lite xmlns="urn:schemas-upnp-org:metadata-1-0/DIDL-Lite/" """)
            append("""xmlns:dc="http://purl.org/dc/elements/1.1/" """)
            append("""xmlns:upnp="urn:schemas-upnp-org:metadata-1-0/upnp/">""")
            append("""<item id="0" parentID="-1" restricted="1">""")
            append("<dc:title>").append(escapeXml(item.title)).append("</dc:title>")
            if (artist.isNotBlank()) {
                append("<upnp:artist>").append(escapeXml(artist)).append("</upnp:artist>")
            }
            append("<upnp:class>").append(upnpClass).append("</upnp:class>")
            append("<res ").append(resAttrs).append(">").append(escapeXml(mediaUrl)).append("</res>")
            append("</item></DIDL-Lite>")
        }
    }

    internal fun extractXmlTagValue(xml: String, tagName: String): String? {
        val regex = Regex("<(?:[\\w-]+:)?${Regex.escape(tagName)}(?:\\s[^>]*)?>(.*?)</(?:[\\w-]+:)?${Regex.escape(tagName)}>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
        val raw = regex.find(xml)?.groupValues?.getOrNull(1)?.trim() ?: return null
        return unescapeXml(raw)
    }

    internal fun parseDlnaTimeMs(raw: String?): Long {
        if (raw.isNullOrBlank() || raw.equals("NOT_IMPLEMENTED", true)) return 0L
        val parts = raw.trim().substringBefore('.').split(':')
        if (parts.size != 3) return 0L
        val h = parts[0].toLongOrNull() ?: return 0L
        val m = parts[1].toLongOrNull() ?: return 0L
        val s = parts[2].toLongOrNull() ?: return 0L
        return ((h * 3600L) + (m * 60L) + s).coerceAtLeast(0L) * 1000L
    }

    internal fun formatDlnaTime(ms: Long): String {
        val totalSec = (ms / 1000L).coerceAtLeast(0L)
        val h = totalSec / 3600L
        val m = (totalSec % 3600L) / 60L
        val s = totalSec % 60L
        return String.format(java.util.Locale.US, "%02d:%02d:%02d", h, m, s)
    }

    private fun resolveUrl(baseUrl: String, relativeOrAbsolute: String): String? {
        val cleaned = relativeOrAbsolute.trim()
        if (cleaned.isEmpty()) return null
        return runCatching { URI(baseUrl).resolve(cleaned).toString() }.getOrNull()
    }

    private fun buildMSearchPayload(searchTarget: String): String =
        "M-SEARCH * HTTP/1.1\r\n" +
            "HOST: $SSDP_ADDRESS:$SSDP_PORT\r\n" +
            "MAN: \"ssdp:discover\"\r\n" +
            "MX: 2\r\n" +
            "ST: $searchTarget\r\n" +
            "\r\n"

    private fun escapeXml(value: String): String = buildString(value.length) {
        for (ch in value) {
            when (ch) {
                '&' -> append("&amp;")
                '<' -> append("&lt;")
                '>' -> append("&gt;")
                '"' -> append("&quot;")
                '\'' -> append("&apos;")
                else -> append(ch)
            }
        }
    }

    private fun unescapeXml(value: String): String = value
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&quot;", "\"")
        .replace("&apos;", "'")
        .replace("&amp;", "&")

    companion object {
        private const val SSDP_ADDRESS = "239.255.255.250"
        private const val SSDP_PORT = 1900
        private const val DEFAULT_DISCOVERY_TIMEOUT_MS = 4500
        private const val HTTP_CONNECT_TIMEOUT_MS = 4000
        private const val HTTP_READ_TIMEOUT_MS = 6000
        private const val MAX_RESPONSE_HEADER_BYTES = 16 * 1024
        private const val MAX_RESPONSE_BODY_BYTES = 256 * 1024
    }
}
