package com.example

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import com.example.data.cast.CastConnectionStatus
import com.example.data.cast.CastDevice
import com.example.data.cast.CastLocalMediaServer
import com.example.data.cast.CastMediaItem
import com.example.data.cast.CastMediaKind
import com.example.data.cast.CastProtocol
import com.example.data.cast.CastSessionState
import com.example.data.cast.DlnaDiscoveryAndClient
import com.example.data.cast.LinkUpCastController
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowNetworkCapabilities
import java.io.BufferedReader
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.ServerSocket
import java.net.Socket
import java.net.URL
import java.util.Collections
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class LinkUpCastTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var context: Context
    private lateinit var testScope: CoroutineScope

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        testScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        setWifiConnected(true)
    }

    @After
    fun tearDown() {
        testScope.cancel()
    }

    private fun setWifiConnected(connected: Boolean) {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val shadowCm = shadowOf(cm)
        if (connected) {
            val active = cm.activeNetwork
            if (active != null) {
                val caps = ShadowNetworkCapabilities.newInstance()
                shadowOf(caps).addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
                shadowCm.setNetworkCapabilities(active, caps)
            }
        } else {
            val active = cm.activeNetwork
            if (active != null) {
                val caps = ShadowNetworkCapabilities.newInstance()
                shadowOf(caps).addTransportType(NetworkCapabilities.TRANSPORT_CELLULAR)
                shadowCm.setNetworkCapabilities(active, caps)
            }
        }
    }

    private fun createTempMedia(name: String, content: ByteArray, kind: CastMediaKind, mime: String): CastMediaItem {
        val file = tempFolder.newFile(name)
        file.writeBytes(content)
        return CastMediaItem(
            id = "test:$name",
            kind = kind,
            title = name.substringBeforeLast('.'),
            subtitle = if (kind == CastMediaKind.MUSIC) "Artist Name • 03:00" else "",
            path = file.absolutePath,
            contentUriString = null,
            mimeType = mime,
            extension = name.substringAfterLast('.', ""),
            sizeBytes = content.size.toLong(),
            durationMs = if (kind == CastMediaKind.PICTURE) 0L else 180_000L
        )
    }

    // -------------------------------------------------------------------------
    // 1. CastLocalMediaServer tests
    // -------------------------------------------------------------------------

    @Test
    fun mediaServer_servesFullRangeHeadOptionsAndRejectsInvalidRequests() {
        val payload = ByteArray(1024) { (it % 251).toByte() }
        val item = createTempMedia("clip.mp4", payload, CastMediaKind.VIDEO, "video/mp4")
        val server = CastLocalMediaServer(context, testScope, allowLoopbackForTesting = true)
        try {
            val urlStr = server.startForMedia(item)
            assertNotNull("Expected server URL to be created", urlStr)
            val url = URL(urlStr!!)
            assertTrue(server.isRunning())

            // Full GET with DLNA feature request header
            val getConn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                setRequestProperty("getcontentFeatures.dlna.org", "1")
            }
            assertEquals(200, getConn.responseCode)
            assertEquals("video/mp4", getConn.getHeaderField("Content-Type"))
            assertEquals("bytes", getConn.getHeaderField("Accept-Ranges"))
            assertEquals("Streaming", getConn.getHeaderField("transferMode.dlna.org"))
            assertNotNull(getConn.getHeaderField("contentFeatures.dlna.org"))
            assertEquals("no-cache", getConn.getHeaderField("Cache-Control"))
            assertEquals("*", getConn.getHeaderField("Access-Control-Allow-Origin"))
            assertArrayEquals(payload, getConn.inputStream.readBytes())
            getConn.disconnect()

            // HEAD request returns empty body and exact Content-Length
            val headConn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "HEAD"
            }
            assertEquals(200, headConn.responseCode)
            assertEquals(payload.size.toLong(), headConn.contentLengthLong)
            assertEquals(0, headConn.inputStream.readBytes().size)
            headConn.disconnect()

            // OPTIONS preflight
            val optConn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "OPTIONS"
            }
            assertEquals(200, optConn.responseCode)
            assertEquals("*", optConn.getHeaderField("Access-Control-Allow-Origin"))
            optConn.disconnect()

            // 206 Partial Content (start-end)
            val rangeConn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                setRequestProperty("Range", "bytes=100-199")
            }
            assertEquals(206, rangeConn.responseCode)
            assertEquals("bytes 100-199/1024", rangeConn.getHeaderField("Content-Range"))
            assertArrayEquals(payload.copyOfRange(100, 200), rangeConn.inputStream.readBytes())
            rangeConn.disconnect()

            // 206 Open-ended range
            val openRangeConn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                setRequestProperty("Range", "bytes=900-")
            }
            assertEquals(206, openRangeConn.responseCode)
            assertEquals("bytes 900-1023/1024", openRangeConn.getHeaderField("Content-Range"))
            assertArrayEquals(payload.copyOfRange(900, 1024), openRangeConn.inputStream.readBytes())
            openRangeConn.disconnect()

            // 206 Suffix range
            val suffixConn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                setRequestProperty("Range", "bytes=-64")
            }
            assertEquals(206, suffixConn.responseCode)
            assertEquals("bytes 960-1023/1024", suffixConn.getHeaderField("Content-Range"))
            assertArrayEquals(payload.copyOfRange(960, 1024), suffixConn.inputStream.readBytes())
            suffixConn.disconnect()

            // 416 Invalid range
            val badRangeConn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                setRequestProperty("Range", "bytes=5000-6000")
            }
            assertEquals(416, badRangeConn.responseCode)
            badRangeConn.disconnect()

            // 404 Wrong token & prefix bypass attempt
            val wrongUrl = URL("http://${url.host}:${url.port}/cast/wrongtoken.mp4")
            assertEquals(404, (wrongUrl.openConnection() as HttpURLConnection).responseCode)

            val prefixBypassPath = url.path.substringBeforeLast('.') + "extra.mp4"
            val bypassUrl = URL("http://${url.host}:${url.port}$prefixBypassPath")
            assertEquals(404, (bypassUrl.openConnection() as HttpURLConnection).responseCode)

            // 405 POST not allowed
            val postConn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
            }
            assertEquals(405, postConn.responseCode)
            postConn.disconnect()
        } finally {
            server.stop()
            assertFalse(server.isRunning())
        }
    }

    @Test
    fun mediaServer_streamsLargeFileRangeWithoutBufferingWholeFile() {
        val file = tempFolder.newFile("large_movie.mp4")
        val chunk = ByteArray(64 * 1024) { (it * 7 % 256).toByte() }
        // 4 MB file
        file.outputStream().use { out ->
            repeat(64) { block ->
                val marked = chunk.copyOf()
                marked[0] = block.toByte()
                out.write(marked)
            }
        }
        val totalLen = file.length()
        assertEquals(4L * 1024L * 1024L, totalLen)

        val item = CastMediaItem(
            id = "video:large",
            kind = CastMediaKind.VIDEO,
            title = "Large Movie",
            subtitle = "",
            path = file.absolutePath,
            contentUriString = null,
            mimeType = "video/mp4",
            extension = "mp4",
            sizeBytes = totalLen,
            durationMs = 3_600_000L
        )

        val server = CastLocalMediaServer(context, testScope, allowLoopbackForTesting = true)
        try {
            val url = URL(server.startForMedia(item)!!)
            // Request 2 KB right in block #40
            val start = 40L * 64L * 1024L
            val end = start + 2047L
            val conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                setRequestProperty("Range", "bytes=$start-$end")
            }
            assertEquals(206, conn.responseCode)
            val bytes = conn.inputStream.readBytes()
            assertEquals(2048, bytes.size)
            assertEquals(40.toByte(), bytes[0])
            conn.disconnect()
        } finally {
            server.stop()
        }
    }

    @Test
    fun mediaServer_rejectsZeroByteAndMissingFiles() {
        val emptyFile = tempFolder.newFile("empty.mp4")
        val emptyItem = CastMediaItem(
            id = "video:empty",
            kind = CastMediaKind.VIDEO,
            title = "Empty",
            subtitle = "",
            path = emptyFile.absolutePath,
            contentUriString = null,
            mimeType = "video/mp4",
            extension = "mp4",
            sizeBytes = 0L
        )
        val missingItem = emptyItem.copy(path = File(tempFolder.root, "does_not_exist.mp4").absolutePath)
        val server = CastLocalMediaServer(context, testScope, allowLoopbackForTesting = true)
        assertNull(server.startForMedia(emptyItem))
        assertNull(server.startForMedia(missingItem))
    }

    // -------------------------------------------------------------------------
    // 2. DlnaDiscoveryAndClient unit & SSRF tests
    // -------------------------------------------------------------------------

    @Test
    fun dlnaClient_parsesSsdpXmlDidlAndTimeHelpersAndBlocksPublicHosts() {
        val client = DlnaDiscoveryAndClient(allowLoopbackForTesting = false)

        // SSRF protection
        assertFalse(client.isAllowedLanHost("8.8.8.8"))
        assertFalse(client.isAllowedLanHost("1.1.1.1"))
        assertFalse(client.isAllowedLanHost("127.0.0.1"))
        assertTrue(client.isAllowedLanHost("192.168.1.50"))
        assertTrue(client.isAllowedLanHost("10.0.0.2"))
        assertTrue(client.isAllowedLanHost("172.16.0.5"))

        // SSDP headers
        val ssdp = "HTTP/1.1 200 OK\r\n" +
            "LOCATION: http://192.168.1.20:9197/dmr\r\n" +
            "USN: uuid:tv-123::urn:schemas-upnp-org:device:MediaRenderer:1\r\n" +
            "ST: urn:schemas-upnp-org:device:MediaRenderer:1\r\n\r\n"
        val headers = client.parseSsdpHeaders(ssdp)
        assertEquals("http://192.168.1.20:9197/dmr", headers["location"])
        assertEquals("uuid:tv-123::urn:schemas-upnp-org:device:MediaRenderer:1", headers["usn"])

        // UPnP Device Description XML with relative and absolute controlURLs
        val xml = """
            <?xml version="1.0"?>
            <root xmlns="urn:schemas-upnp-org:device-1-0">
              <device>
                <friendlyName>Living Room TV</friendlyName>
                <manufacturer>Acme</manufacturer>
                <modelName>SmartTV 4K</modelName>
                <UDN>uuid:living-room-tv</UDN>
                <serviceList>
                  <service>
                    <serviceType>urn:schemas-upnp-org:service:AVTransport:1</serviceType>
                    <controlURL>/upnp/control/AVTransport1</controlURL>
                  </service>
                  <service>
                    <serviceType>urn:schemas-upnp-org:service:RenderingControl:1</serviceType>
                    <controlURL>http://192.168.1.20:9197/upnp/control/RenderingControl1</controlURL>
                  </service>
                </serviceList>
              </device>
            </root>
        """.trimIndent()
        val parsed = client.parseDeviceDescriptionXml(xml, "http://192.168.1.20:9197/dmr")
        assertNotNull(parsed)
        assertEquals("Living Room TV", parsed!!.friendlyName)
        assertEquals("SmartTV 4K", parsed.modelName)
        assertEquals("http://192.168.1.20:9197/upnp/control/AVTransport1", parsed.avTransportControlUrl)
        assertEquals("http://192.168.1.20:9197/upnp/control/RenderingControl1", parsed.renderingControlUrl)

        // DIDL-Lite XML escaping for VIDEO, MUSIC, PICTURE
        val videoItem = createTempMedia("A&B <Movie>.mp4", byteArrayOf(1, 2, 3), CastMediaKind.VIDEO, "video/mp4")
        val videoDidl = client.buildDidlLiteMetadata("http://192.168.1.5:8080/cast/x.mp4?a=1&b=2", videoItem)
        assertTrue(videoDidl.contains("object.item.videoItem"))
        assertTrue(videoDidl.contains("A&amp;B &lt;Movie&gt;"))
        assertTrue(videoDidl.contains("a=1&amp;b=2"))

        val musicItem = createTempMedia("song.mp3", byteArrayOf(1, 2, 3), CastMediaKind.MUSIC, "audio/mpeg")
        val musicDidl = client.buildDidlLiteMetadata("http://192.168.1.5:8080/cast/y.mp3", musicItem)
        assertTrue(musicDidl.contains("object.item.audioItem.musicTrack"))
        assertTrue(musicDidl.contains("<upnp:artist>Artist Name</upnp:artist>"))

        val photoItem = createTempMedia("pic.jpg", byteArrayOf(1, 2, 3), CastMediaKind.PICTURE, "image/jpeg")
        val photoDidl = client.buildDidlLiteMetadata("http://192.168.1.5:8080/cast/z.jpg", photoItem)
        assertTrue(photoDidl.contains("object.item.imageItem.photo"))
        assertTrue(photoDidl.contains("DLNA.ORG_OP=00"))

        // Time helpers
        assertEquals(3_723_000L, client.parseDlnaTimeMs("01:02:03"))
        assertEquals(0L, client.parseDlnaTimeMs("NOT_IMPLEMENTED"))
        assertEquals("01:02:03", client.formatDlnaTime(3_723_000L))
    }

    // -------------------------------------------------------------------------
    // 3. Full Loopback Mock DLNA Smart TV Integration Test
    // -------------------------------------------------------------------------

    private class MockDlnaTvServer {
        private val serverSocket = ServerSocket(0)
        private val executor = Executors.newCachedThreadPool()
        private val running = AtomicBoolean(true)

        val port: Int get() = serverSocket.localPort
        val descriptionUrl: String get() = "http://127.0.0.1:$port/description.xml"
        val receivedActions: MutableList<String> = Collections.synchronizedList(mutableListOf())
        val lastMediaUri = AtomicReference<String?>(null)
        val fetchedMediaBytes = AtomicInteger(0)
        val transportState = AtomicReference("STOPPED")
        val currentVolume = AtomicInteger(40)
        val currentMute = AtomicBoolean(false)
        val currentPosSeconds = AtomicInteger(0)
        val failNextSoap = AtomicBoolean(false)

        fun start() {
            executor.execute {
                while (running.get() && !serverSocket.isClosed) {
                    try {
                        val sock = serverSocket.accept()
                        executor.execute { handle(sock) }
                    } catch (_: Exception) {
                        break
                    }
                }
            }
        }

        fun fetchMediaUrl(urlString: String): ByteArray {
            val bytes = (URL(urlString).openConnection() as HttpURLConnection).run {
                requestMethod = "GET"
                val data = inputStream.readBytes()
                disconnect()
                data
            }
            fetchedMediaBytes.set(bytes.size)
            return bytes
        }

        private fun handle(sock: Socket) {
            sock.use { s ->
                val reader = BufferedReader(InputStreamReader(s.getInputStream()))
                val reqLine = reader.readLine() ?: return
                val headers = HashMap<String, String>()
                while (true) {
                    val line = reader.readLine() ?: break
                    if (line.isBlank()) break
                    val idx = line.indexOf(':')
                    if (idx > 0) headers[line.substring(0, idx).trim().lowercase()] = line.substring(idx + 1).trim()
                }
                val len = headers["content-length"]?.toIntOrNull() ?: 0
                val bodyChars = CharArray(len)
                var readTotal = 0
                while (readTotal < len) {
                    val r = reader.read(bodyChars, readTotal, len - readTotal)
                    if (r <= 0) break
                    readTotal += r
                }
                val body = String(bodyChars, 0, readTotal)
                val path = reqLine.split(" ").getOrNull(1).orEmpty()
                val out = s.getOutputStream()

                if (path == "/description.xml") {
                    val xml = """
                        <?xml version="1.0"?>
                        <root xmlns="urn:schemas-upnp-org:device-1-0">
                          <device>
                            <friendlyName>Test DLNA TV</friendlyName>
                            <manufacturer>LinkUpTest</manufacturer>
                            <modelName>MockRenderer</modelName>
                            <UDN>uuid:mock-tv-1</UDN>
                            <serviceList>
                              <service>
                                <serviceType>urn:schemas-upnp-org:service:AVTransport:1</serviceType>
                                <controlURL>/AVTransport</controlURL>
                              </service>
                              <service>
                                <serviceType>urn:schemas-upnp-org:service:RenderingControl:1</serviceType>
                                <controlURL>/RenderingControl</controlURL>
                              </service>
                            </serviceList>
                          </device>
                        </root>
                    """.trimIndent()
                    writeHttp(out, "200 OK", "text/xml; charset=utf-8", xml)
                    return
                }

                val action = headers["soapaction"].orEmpty().substringAfter('#').trim('"')
                receivedActions.add(action)
                if (failNextSoap.getAndSet(false)) {
                    val fault = """<s:Envelope xmlns:s="http://schemas.xmlsoap.org/soap/envelope/"><s:Body><s:Fault><faultstring>UPnPError</faultstring><detail><UPnPError><errorDescription>Receiver busy</errorDescription></UPnPError></detail></s:Fault></s:Body></s:Envelope>"""
                    writeHttp(out, "500 Internal Server Error", "text/xml; charset=utf-8", fault)
                    return
                }

                val respXml = when (action) {
                    "GetTransportInfo" ->
                        """<u:GetTransportInfoResponse><CurrentTransportState>${transportState.get()}</CurrentTransportState><CurrentTransportStatus>OK</CurrentTransportStatus></u:GetTransportInfoResponse>"""
                    "GetPositionInfo" -> {
                        val sec = currentPosSeconds.get()
                        val rel = String.format(java.util.Locale.US, "%02d:%02d:%02d", sec / 3600, (sec % 3600) / 60, sec % 60)
                        """<u:GetPositionInfoResponse><RelTime>$rel</RelTime><TrackDuration>00:03:00</TrackDuration></u:GetPositionInfoResponse>"""
                    }
                    "SetAVTransportURI" -> {
                        val uri = Regex("<CurrentURI>(.*?)</CurrentURI>").find(body)?.groupValues?.getOrNull(1)
                            ?.replace("&amp;", "&")
                        lastMediaUri.set(uri)
                        """<u:SetAVTransportURIResponse/>"""
                    }
                    "Play" -> {
                        transportState.set("PLAYING")
                        """<u:PlayResponse/>"""
                    }
                    "Pause" -> {
                        transportState.set("PAUSED_PLAYBACK")
                        """<u:PauseResponse/>"""
                    }
                    "Stop" -> {
                        transportState.set("STOPPED")
                        """<u:StopResponse/>"""
                    }
                    "Seek" -> {
                        val target = Regex("<Target>(.*?)</Target>").find(body)?.groupValues?.getOrNull(1).orEmpty()
                        val parts = target.split(":")
                        if (parts.size == 3) {
                            currentPosSeconds.set(parts[0].toInt() * 3600 + parts[1].toInt() * 60 + parts[2].toInt())
                        }
                        """<u:SeekResponse/>"""
                    }
                    "GetVolume" ->
                        """<u:GetVolumeResponse><CurrentVolume>${currentVolume.get()}</CurrentVolume></u:GetVolumeResponse>"""
                    "SetVolume" -> {
                        val vol = Regex("<DesiredVolume>(\\d+)</DesiredVolume>").find(body)?.groupValues?.getOrNull(1)?.toIntOrNull()
                        if (vol != null) currentVolume.set(vol)
                        """<u:SetVolumeResponse/>"""
                    }
                    "GetMute" ->
                        """<u:GetMuteResponse><CurrentMute>${if (currentMute.get()) "1" else "0"}</CurrentMute></u:GetMuteResponse>"""
                    "SetMute" -> {
                        val m = Regex("<DesiredMute>(\\d+)</DesiredMute>").find(body)?.groupValues?.getOrNull(1)
                        currentMute.set(m == "1")
                        """<u:SetMuteResponse/>"""
                    }
                    else -> "<Unknown/>"
                }
                val envelope = """<?xml version="1.0"?><s:Envelope xmlns:s="http://schemas.xmlsoap.org/soap/envelope/"><s:Body>$respXml</s:Body></s:Envelope>"""
                writeHttp(out, "200 OK", "text/xml; charset=utf-8", envelope)
            }
        }

        private fun writeHttp(out: java.io.OutputStream, status: String, contentType: String, body: String) {
            val bytes = body.toByteArray(Charsets.UTF_8)
            val header = "HTTP/1.1 $status\r\nContent-Type: $contentType\r\nContent-Length: ${bytes.size}\r\nConnection: close\r\n\r\n"
            out.write(header.toByteArray(Charsets.US_ASCII))
            out.write(bytes)
            out.flush()
        }

        fun close() {
            running.set(false)
            runCatching { serverSocket.close() }
            executor.shutdownNow()
        }
    }

    @Test
    fun dlnaClient_endToEndControlAndSoapFaultHandling() = runBlocking {
        val tv = MockDlnaTvServer()
        tv.start()
        val client = DlnaDiscoveryAndClient(allowLoopbackForTesting = true)
        try {
            val device = client.fetchAndParseDevice(tv.descriptionUrl)
            assertNotNull(device)
            assertEquals("Test DLNA TV", device!!.name)
            assertEquals(CastProtocol.DLNA, device.protocol)

            val item = createTempMedia("video.mp4", byteArrayOf(1, 2, 3, 4), CastMediaKind.VIDEO, "video/mp4")
            assertTrue(client.setAvTransportUri(device, "http://127.0.0.1:12345/cast/abc.mp4", item).isSuccess)
            assertTrue(client.play(device).isSuccess)
            assertTrue(client.getTransportInfo(device).getOrThrow().isPlaying)

            assertTrue(client.pause(device).isSuccess)
            assertTrue(client.getTransportInfo(device).getOrThrow().isPaused)

            assertTrue(client.seek(device, 65_000L).isSuccess)
            assertEquals(65_000L, client.getPositionInfo(device).getOrThrow().positionMs)

            assertTrue(client.setVolume(device, 0.72f).isSuccess)
            assertEquals(0.72f, client.getVolume(device).getOrThrow(), 0.01f)

            assertTrue(client.setMute(device, true).isSuccess)
            assertTrue(client.getMute(device).getOrThrow())

            assertTrue(client.stop(device).isSuccess)
            assertTrue(client.getTransportInfo(device).getOrThrow().isStopped)

            // SOAP fault propagation
            tv.failNextSoap.set(true)
            val err = client.play(device)
            assertTrue(err.isFailure)
            assertTrue(err.exceptionOrNull()!!.message!!.contains("Receiver busy"))
        } finally {
            tv.close()
        }
    }

    // -------------------------------------------------------------------------
    // 4. LinkUpCastController end-to-end, VIP, offline, disconnect, & errors
    // -------------------------------------------------------------------------

    private fun awaitState(timeoutMs: Long = 4000L, condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(25))
            if (condition()) return
            Thread.sleep(25L)
        }
        shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(50))
    }

    @Test
    fun controller_enforcesVipAndDisconnectsOnRevocation() {
        var vip = false
        val controller = LinkUpCastController(
            context = context,
            scope = testScope,
            isVipAllowedProvider = { vip },
            mediaServer = CastLocalMediaServer(context, testScope, allowLoopbackForTesting = true),
            dlnaClient = DlnaDiscoveryAndClient(allowLoopbackForTesting = true)
        )
        try {
            val expectedVipMsg = context.getString(R.string.cast_vip_required_error)
            controller.startDiscovery()
            assertFalse(controller.state.value.isDiscovering)
            assertEquals(expectedVipMsg, controller.state.value.errorMessage)

            val fakeDev = CastDevice("dlna:1", "TV", "SmartTV", CastProtocol.DLNA, avTransportControlUrl = "http://127.0.0.1:9/AV")
            controller.connectToDevice(fakeDev)
            assertNull(controller.state.value.connectedDevice)
            assertEquals(expectedVipMsg, controller.state.value.errorMessage)

            // Connect with VIP enabled, then revoke VIP mid-session
            val tv = MockDlnaTvServer()
            tv.start()
            try {
                vip = true
                val dlnaDev = DlnaDiscoveryAndClient(allowLoopbackForTesting = true).fetchAndParseDevice(tv.descriptionUrl)!!
                controller.connectToDevice(dlnaDev)
                awaitState { controller.state.value.isConnected }
                assertTrue(controller.state.value.isConnected)

                vip = false
                controller.togglePlayPause()
                awaitState { !controller.state.value.isConnected }
                assertFalse(controller.state.value.isConnected)
                assertEquals(expectedVipMsg, controller.state.value.errorMessage)
            } finally {
                tv.close()
            }
        } finally {
            controller.release()
        }
    }

    @Test
    fun controller_offlineWifiRequiredAndUnreachableAndInvalidDisplayFailHonestly() {
        val controller = LinkUpCastController(
            context = context,
            scope = testScope,
            isVipAllowedProvider = { true },
            mediaServer = CastLocalMediaServer(context, testScope, allowLoopbackForTesting = true),
            dlnaClient = DlnaDiscoveryAndClient(allowLoopbackForTesting = true)
        )
        try {
            // 1. Offline / cellular only
            setWifiConnected(false)
            controller.startDiscovery()
            assertFalse(controller.state.value.isOnWifi)
            assertEquals(context.getString(R.string.cast_error_wifi_required), controller.state.value.errorMessage)

            val dlnaDev = CastDevice(
                id = "dlna:unreachable",
                name = "Offline TV",
                deviceType = "SmartTV",
                protocol = CastProtocol.DLNA,
                avTransportControlUrl = "http://127.0.0.1:1/AVTransport"
            )
            controller.connectToDevice(dlnaDev)
            assertFalse(controller.state.value.isConnected)

            // 2. Back on Wi-Fi, unreachable DLNA TV must NOT fake connected
            setWifiConnected(true)
            controller.connectToDevice(dlnaDev)
            awaitState { controller.state.value.connectingDeviceId == null && controller.state.value.errorMessage != null }
            assertFalse(controller.state.value.isConnected)
            assertNull(controller.state.value.connectedDevice)
            assertFalse(controller.state.value.isPlaying)

            // 3. Invalid Miracast display must NOT fake connected
            val miracast = CastDevice(
                id = "display:99999",
                name = "Missing Display",
                deviceType = "Miracast",
                protocol = CastProtocol.MIRACAST
            )
            controller.connectToDevice(miracast)
            assertFalse(controller.state.value.isConnected)
            assertEquals(
                context.getString(R.string.cast_error_device_unavailable, "Missing Display"),
                controller.state.value.errorMessage
            )
        } finally {
            controller.release()
        }
    }

    @Test
    fun controller_dlnaEndToEndVideoMusicPictureControlsAndDisconnect() {
        val tv = MockDlnaTvServer()
        tv.start()
        val mediaServer = CastLocalMediaServer(context, testScope, allowLoopbackForTesting = true)
        val dlnaClient = DlnaDiscoveryAndClient(allowLoopbackForTesting = true)
        val controller = LinkUpCastController(
            context = context,
            scope = testScope,
            isVipAllowedProvider = { true },
            mediaServer = mediaServer,
            dlnaClient = dlnaClient
        )
        try {
            val tvDevice = dlnaClient.fetchAndParseDevice(tv.descriptionUrl)!!
            val videoBytes = ByteArray(2048) { (it % 127).toByte() }
            val musicBytes = ByteArray(1024) { (it % 97).toByte() }
            val photoBytes = ByteArray(512) { (it % 53).toByte() }
            val video = createTempMedia("movie.mp4", videoBytes, CastMediaKind.VIDEO, "video/mp4")
            val music = createTempMedia("track.mp3", musicBytes, CastMediaKind.MUSIC, "audio/mpeg")
            val photo = createTempMedia("photo.jpg", photoBytes, CastMediaKind.PICTURE, "image/jpeg")

            // Connect
            controller.connectToDevice(tvDevice)
            awaitState { controller.state.value.isConnected }
            assertEquals(CastConnectionStatus.CONNECTED, controller.state.value.connectedDevice?.status)
            assertEquals(0.40f, controller.state.value.volume, 0.01f)

            // Cast Video & verify real HTTP stream bytes
            controller.castMedia(video, listOf(video, music, photo))
            awaitState { controller.state.value.currentMedia?.id == video.id && controller.state.value.isPlaying }
            assertTrue(controller.state.value.hasNext)
            assertFalse(controller.state.value.hasPrevious)
            val videoUrl = tv.lastMediaUri.get()!!
            assertArrayEquals(videoBytes, tv.fetchMediaUrl(videoUrl))

            // Pause & Resume
            controller.togglePlayPause()
            awaitState { !controller.state.value.isPlaying && tv.transportState.get() == "PAUSED_PLAYBACK" }
            controller.togglePlayPause()
            awaitState { controller.state.value.isPlaying && tv.transportState.get() == "PLAYING" }

            // Seek (debounced 150ms)
            controller.seekTo(42_000L)
            awaitState(timeoutMs = 2000L) { tv.currentPosSeconds.get() == 42 }
            assertEquals(42, tv.currentPosSeconds.get())

            // Volume 0 -> auto-mutes TV, Volume 0.65 -> auto-unmutes TV
            controller.setVolume(0f)
            awaitState { controller.state.value.isMuted && tv.currentMute.get() }
            assertEquals(0, tv.currentVolume.get())

            controller.setVolume(0.65f)
            awaitState { !controller.state.value.isMuted && !tv.currentMute.get() && tv.currentVolume.get() == 65 }

            // Toggle mute on/off
            controller.toggleMute()
            awaitState { controller.state.value.isMuted && tv.currentMute.get() }
            controller.toggleMute()
            awaitState { !controller.state.value.isMuted && !tv.currentMute.get() }

            // Next -> Music
            controller.playNext()
            awaitState { controller.state.value.currentMedia?.id == music.id && tv.lastMediaUri.get()?.endsWith(".mp3") == true }
            assertArrayEquals(musicBytes, tv.fetchMediaUrl(tv.lastMediaUri.get()!!))
            assertTrue(controller.state.value.hasPrevious)
            assertTrue(controller.state.value.hasNext)

            // Next -> Picture (isPlaying stays false for static photos)
            controller.playNext()
            awaitState { controller.state.value.currentMedia?.id == photo.id && tv.lastMediaUri.get()?.endsWith(".jpg") == true }
            assertFalse(controller.state.value.isPlaying)
            assertArrayEquals(photoBytes, tv.fetchMediaUrl(tv.lastMediaUri.get()!!))

            // Disconnect sends Stop and stops media server
            controller.disconnect()
            awaitState { !controller.state.value.isConnected && tv.receivedActions.contains("Stop") }
            assertFalse(mediaServer.isRunning())
            assertNull(controller.state.value.connectedDevice)
            assertNull(controller.state.value.currentMedia)
        } finally {
            controller.release()
            tv.close()
        }
    }

    @Test
    fun castModels_mimeInferenceAndQueueFlags() {
        assertEquals("video/x-matroska", CastMediaItem.inferMimeType("mkv", CastMediaKind.VIDEO))
        assertEquals("audio/flac", CastMediaItem.inferMimeType("flac", CastMediaKind.MUSIC))
        assertEquals("image/webp", CastMediaItem.inferMimeType("webp", CastMediaKind.PICTURE))

        val item = createTempMedia("a.mp4", byteArrayOf(1), CastMediaKind.VIDEO, "video/mp4")
        val state = CastSessionState(mediaQueue = listOf(item, item.copy(id = "b")), currentQueueIndex = 0)
        assertFalse(state.hasPrevious)
        assertTrue(state.hasNext)
    }
}
