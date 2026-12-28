package com.example.localshare.engine

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import com.example.localshare.model.LocalNearbyDevice
import java.net.Inet4Address
import java.net.NetworkInterface
import java.util.Locale
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Local network helper strictly for LAN / Wi-Fi / Hotspot IPv4 discovery and mDNS (NSD).
 * Never uses internet endpoints.
 */
object LocalShareNetwork {

    const val NSD_SERVICE_TYPE = "_linkupshare._tcp."
    const val ROLE_RECEIVER = "rx"
    const val ROLE_SENDER = "tx"

    class NsdRegistrationHandle(
        private val nsdManager: NsdManager,
        private val listener: NsdManager.RegistrationListener
    ) {
        private val released = AtomicBoolean(false)
        fun unregister() {
            if (released.compareAndSet(false, true)) {
                runCatching { nsdManager.unregisterService(listener) }
            }
        }
    }

    class NsdDiscoveryHandle(
        private val nsdManager: NsdManager,
        private val listener: NsdManager.DiscoveryListener,
        private val multicastLock: WifiManager.MulticastLock?
    ) {
        private val released = AtomicBoolean(false)
        fun stop() {
            if (released.compareAndSet(false, true)) {
                runCatching { nsdManager.stopServiceDiscovery(listener) }
                runCatching {
                    if (multicastLock?.isHeld == true) multicastLock.release()
                }
            }
        }
    }

    fun isLocalPrivateIpv4(ip: String): Boolean {
        val parts = ip.trim().split('.')
        if (parts.size != 4) return false
        val nums = parts.map { it.toIntOrNull() ?: return false }
        if (nums.any { it !in 0..255 }) return false
        val (a, b) = nums[0] to nums[1]
        return a == 10 ||
            (a == 172 && b in 16..31) ||
            (a == 192 && b == 168) ||
            (a == 169 && b == 254) ||
            a == 127
    }

    fun getLocalDeviceName(): String {
        val model = Build.MODEL.orEmpty().trim()
        val manufacturer = Build.MANUFACTURER.orEmpty().trim()
        return when {
            model.isBlank() -> "LinkUp Device"
            model.startsWith(manufacturer, ignoreCase = true) -> model
            else -> "$manufacturer $model".trim()
        }.take(40)
    }

    fun isOnLocalNetwork(context: Context): Boolean {
        if (!findBestLocalIpv4().isNullOrBlank()) return true
        return try {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
            val net = cm.activeNetwork ?: return false
            val caps = cm.getNetworkCapabilities(net) ?: return false
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
                caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Finds the best reachable local IPv4 address for direct Wi-Fi / Hotspot transfer.
     * Prioritizes Hotspot / Wi-Fi Direct / WLAN interfaces over USB/cellular/loopback.
     */
    fun findBestLocalIpv4(): String? {
        val candidates = mutableListOf<Pair<Int, String>>()
        try {
            val interfaces = NetworkInterface.getNetworkInterfaces() ?: return null
            while (interfaces.hasMoreElements()) {
                val nif = interfaces.nextElement()
                if (!nif.isUp || nif.isLoopback) continue
                val name = nif.name.orEmpty().lowercase(Locale.ROOT)
                if (name.startsWith("rmnet") || name.startsWith("ccmni") || name.startsWith("pdp") ||
                    name.startsWith("tun") || name.startsWith("ppp") || name.startsWith("dummy")
                ) continue

                val priority = when {
                    name.startsWith("ap") || name.startsWith("softap") || name.startsWith("swlan") -> 100
                    name.startsWith("p2p") -> 95
                    name.startsWith("wlan") || name.startsWith("wifi") -> 90
                    name.startsWith("eth") || name.startsWith("en") -> 70
                    name.startsWith("rndis") || name.startsWith("usb") -> 50
                    else -> 20
                }

                val addrs = nif.inetAddresses
                while (addrs.hasMoreElements()) {
                    val addr = addrs.nextElement()
                    if (addr is Inet4Address && !addr.isLoopbackAddress) {
                        val ip = addr.hostAddress.orEmpty()
                        if (isLocalPrivateIpv4(ip) && !ip.startsWith("127.")) {
                            candidates.add(priority to ip)
                        }
                    }
                }
            }
        } catch (_: Exception) {
            return null
        }
        return candidates.maxByOrNull { it.first }?.second
    }

    /**
     * Registers a local LinkUp Share NSD service with role, device name, protocol, and TLS cert fingerprint.
     * Never broadcasts the session token over multicast.
     */
    fun registerNsdService(
        context: Context,
        port: Int,
        deviceName: String,
        role: String,
        certFingerprint: String
    ): NsdRegistrationHandle? {
        return try {
            val nsd = context.getSystemService(Context.NSD_SERVICE) as? NsdManager ?: return null
            val safeName = deviceName.replace(Regex("[^A-Za-z0-9-]"), "").take(14).ifBlank { "Device" }
            val info = NsdServiceInfo().apply {
                serviceName = "LinkUp-$role-$safeName-${port % 1000}"
                serviceType = NSD_SERVICE_TYPE
                setPort(port)
                setAttribute("role", role)
                setAttribute("name", deviceName.take(36))
                setAttribute("proto", "https")
                if (LocalShareTls.isValidFingerprint(certFingerprint)) {
                    setAttribute("fp", certFingerprint.lowercase(Locale.ROOT))
                }
            }
            val listener = object : NsdManager.RegistrationListener {
                override fun onServiceRegistered(serviceInfo: NsdServiceInfo) = Unit
                override fun onRegistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) = Unit
                override fun onServiceUnregistered(serviceInfo: NsdServiceInfo) = Unit
                override fun onUnregistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) = Unit
            }
            nsd.registerService(info, NsdManager.PROTOCOL_DNS_SD, listener)
            NsdRegistrationHandle(nsd, listener)
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Discovers nearby LinkUp receivers on the same Wi-Fi network via mDNS (NSD).
     * Serializes `resolveService` calls so older Android stacks never drop concurrent resolutions.
     */
    fun discoverNearbyReceivers(
        context: Context,
        localIp: String?,
        onDeviceFound: (LocalNearbyDevice) -> Unit,
        onDeviceLost: (String) -> Unit
    ): NsdDiscoveryHandle? {
        return try {
            val nsd = context.getSystemService(Context.NSD_SERVICE) as? NsdManager ?: return null
            val wifiManager = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
            val multicastLock = runCatching {
                wifiManager?.createMulticastLock("linkup_share_nsd")?.apply {
                    setReferenceCounted(false)
                    acquire()
                }
            }.getOrNull()

            val resolveQueue = ConcurrentLinkedQueue<NsdServiceInfo>()
            val resolving = AtomicBoolean(false)

            fun drainQueue() {
                if (!resolving.compareAndSet(false, true)) return
                val next = resolveQueue.poll()
                if (next == null) {
                    resolving.set(false)
                    return
                }
                try {
                    nsd.resolveService(next, object : NsdManager.ResolveListener {
                        override fun onResolveFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {
                            resolving.set(false)
                            drainQueue()
                        }

                        override fun onServiceResolved(serviceInfo: NsdServiceInfo) {
                            try {
                                val attrs = serviceInfo.attributes
                                val role = attrs["role"]?.let { String(it, Charsets.UTF_8) }.orEmpty()
                                val fp = attrs["fp"]?.let { String(it, Charsets.UTF_8) }.orEmpty().trim().lowercase(Locale.ROOT)
                                val proto = attrs["proto"]?.let { String(it, Charsets.UTF_8) }.orEmpty().ifBlank { "https" }
                                val displayName = attrs["name"]?.let { String(it, Charsets.UTF_8) }
                                    ?.takeIf { it.isNotBlank() }
                                    ?: serviceInfo.serviceName.orEmpty()
                                val host = serviceInfo.host?.hostAddress.orEmpty()
                                val port = serviceInfo.port
                                val isSelf = !localIp.isNullOrBlank() && host == localIp
                                if (role == ROLE_RECEIVER &&
                                    !isSelf &&
                                    port in 1..65535 &&
                                    isLocalPrivateIpv4(host) &&
                                    !host.startsWith("127.") &&
                                    proto == "https" &&
                                    LocalShareTls.isValidFingerprint(fp)
                                ) {
                                    onDeviceFound(
                                        LocalNearbyDevice(
                                            id = "$host:$port",
                                            serviceName = serviceInfo.serviceName.orEmpty(),
                                            deviceName = displayName,
                                            ipAddress = host,
                                            port = port,
                                            certFingerprint = fp,
                                            protocol = proto
                                        )
                                    )
                                }
                            } finally {
                                resolving.set(false)
                                drainQueue()
                            }
                        }
                    })
                } catch (_: Exception) {
                    resolving.set(false)
                    drainQueue()
                }
            }

            val discoveryListener = object : NsdManager.DiscoveryListener {
                override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) = Unit
                override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) = Unit
                override fun onDiscoveryStarted(serviceType: String) = Unit
                override fun onDiscoveryStopped(serviceType: String) = Unit

                override fun onServiceFound(serviceInfo: NsdServiceInfo) {
                    val name = serviceInfo.serviceName.orEmpty()
                    if (!name.startsWith("LinkUp-")) return
                    resolveQueue.offer(serviceInfo)
                    drainQueue()
                }

                override fun onServiceLost(serviceInfo: NsdServiceInfo) {
                    val name = serviceInfo.serviceName.orEmpty()
                    if (name.isNotBlank()) onDeviceLost(name)
                }
            }

            nsd.discoverServices(NSD_SERVICE_TYPE, NsdManager.PROTOCOL_DNS_SD, discoveryListener)
            NsdDiscoveryHandle(nsd, discoveryListener, multicastLock)
        } catch (_: Exception) {
            null
        }
    }
}
