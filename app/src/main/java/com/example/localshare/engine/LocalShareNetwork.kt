package com.example.localshare.engine

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Build
import java.net.Inet4Address
import java.net.NetworkInterface
import java.util.Locale

/**
 * Local network helper strictly for LAN / Wi-Fi / Hotspot IPv4 discovery.
 * Never uses internet endpoints.
 */
object LocalShareNetwork {

    private const val NSD_SERVICE_TYPE = "_linkupshare._tcp."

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
                // Skip cellular/mobile data interfaces explicitly (local-only!)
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

    fun registerNsdService(
        context: Context,
        port: Int,
        deviceName: String
    ): Pair<NsdManager, NsdManager.RegistrationListener>? {
        return try {
            val nsd = context.getSystemService(Context.NSD_SERVICE) as? NsdManager ?: return null
            val info = NsdServiceInfo().apply {
                serviceName = "LinkUp-${deviceName.replace(Regex("[^A-Za-z0-9-]"), "").take(16)}"
                serviceType = NSD_SERVICE_TYPE
                setPort(port)
            }
            val listener = object : NsdManager.RegistrationListener {
                override fun onServiceRegistered(serviceInfo: NsdServiceInfo) = Unit
                override fun onRegistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) = Unit
                override fun onServiceUnregistered(serviceInfo: NsdServiceInfo) = Unit
                override fun onUnregistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) = Unit
            }
            nsd.registerService(info, NsdManager.PROTOCOL_DNS_SD, listener)
            nsd to listener
        } catch (_: Exception) {
            null
        }
    }

    fun unregisterNsdService(handle: Pair<NsdManager, NsdManager.RegistrationListener>?) {
        if (handle == null) return
        runCatching { handle.first.unregisterService(handle.second) }
    }
}
