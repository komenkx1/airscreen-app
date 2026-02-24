package com.airscreen.receiver

import android.content.Context
import android.net.wifi.WifiManager
import android.util.Log
import java.net.Inet4Address
import java.net.InetAddress
import java.net.NetworkInterface
import java.util.UUID
import javax.jmdns.JmDNS
import javax.jmdns.ServiceInfo

class AirPlayBonjourPublisher(
  private val context: Context,
  private val deviceName: String,
  private val deviceId: String,
  private val airPlayPort: Int
) {
  companion object {
    private const val TAG = "AirPlayBonjour"
  }

  private var multicastLock: WifiManager.MulticastLock? = null
  private var jmDns: JmDNS? = null
  private var airPlayService: ServiceInfo? = null
  private var raopService: ServiceInfo? = null

  fun start() {
    val wifiManager = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
    multicastLock = wifiManager.createMulticastLock("airscreen-jmdns-lock").apply {
      setReferenceCounted(false)
      acquire()
    }

    val localAddress = resolveLocalAddress(wifiManager)
    val normalizedDeviceId = normalizeDeviceId(deviceId)
    jmDns = JmDNS.create(localAddress, "$deviceName.local.")

    val airPlayTxt = mapOf(
      "acl" to "0",
      "deviceid" to normalizedDeviceId,
      "features" to AirPlayCapabilities.featureTxtValue(),
      "flags" to "0x4",
      "gcgl" to "0",
      "model" to "AppleTV6,2",
      "pi" to UUID.nameUUIDFromBytes(normalizedDeviceId.toByteArray()).toString(),
      "pk" to "0000000000000000000000000000000000000000",
      "protovers" to "1.1",
      "sf" to AirPlayCapabilities.statusFlagMask().toString(),
      "srcvers" to "366.0",
      "vv" to "2"
    )

    airPlayService = ServiceInfo.create(
      "_airplay._tcp.local.",
      deviceName,
      airPlayPort,
      0,
      0,
      airPlayTxt
    )
    jmDns?.registerService(airPlayService)

    val raopName = "${normalizedDeviceId.replace(":", "")}@$deviceName"
    val raopTxt = mapOf(
      "ch" to "2",
      "cn" to "0,1,2,3",
      "da" to "true",
      "et" to "0,3,5",
      "md" to "0,1,2",
      "pw" to "false",
      "sm" to "false",
      "sr" to "44100",
      "ss" to "16",
      "tp" to "UDP",
      "txtvers" to "1",
      "vn" to "65537",
      "vs" to "366.0"
    )

    raopService = ServiceInfo.create(
      "_raop._tcp.local.",
      raopName,
      airPlayPort,
      0,
      0,
      raopTxt
    )
    jmDns?.registerService(raopService)
    Log.d(TAG, "Bonjour services published on $localAddress:$airPlayPort")
  }

  fun stop() {
    try {
      airPlayService?.let { jmDns?.unregisterService(it) }
      raopService?.let { jmDns?.unregisterService(it) }
      jmDns?.unregisterAllServices()
      jmDns?.close()
    } catch (error: Throwable) {
      Log.w(TAG, "Failed to stop Bonjour cleanly", error)
    } finally {
      airPlayService = null
      raopService = null
      jmDns = null
      try {
        multicastLock?.release()
      } catch (_: Throwable) {
      }
      multicastLock = null
    }
  }

  private fun resolveLocalAddress(wifiManager: WifiManager): InetAddress {
    val wifiAddressInt = wifiManager.connectionInfo?.ipAddress ?: 0
    if (wifiAddressInt != 0) {
      val bytes = byteArrayOf(
        (wifiAddressInt and 0xFF).toByte(),
        (wifiAddressInt shr 8 and 0xFF).toByte(),
        (wifiAddressInt shr 16 and 0xFF).toByte(),
        (wifiAddressInt shr 24 and 0xFF).toByte()
      )
      return InetAddress.getByAddress(bytes)
    }

    val interfaces = NetworkInterface.getNetworkInterfaces()
    while (interfaces.hasMoreElements()) {
      val iface = interfaces.nextElement()
      if (!iface.isUp || iface.isLoopback) {
        continue
      }
      val addresses = iface.inetAddresses
      while (addresses.hasMoreElements()) {
        val address = addresses.nextElement()
        if (address is Inet4Address && !address.isLoopbackAddress) {
          return address
        }
      }
    }

    return InetAddress.getLoopbackAddress()
  }

  private fun normalizeDeviceId(raw: String): String {
    val cleaned = raw
      .replace("-", "")
      .replace(":", "")
      .uppercase()
      .take(12)

    if (cleaned.length == 12) {
      return cleaned.chunked(2).joinToString(":")
    }

    val generated = ByteArray(6)
    UUID.randomUUID().toString()
      .replace("-", "")
      .take(12)
      .chunked(2)
      .forEachIndexed { index, hex ->
        generated[index] = hex.toInt(16).toByte()
      }

    generated[0] = (generated[0].toInt() or 0x02).toByte()
    generated[0] = (generated[0].toInt() and 0xFE).toByte()
    return generated.joinToString(":") { byte -> "%02X".format(byte.toInt() and 0xFF) }
  }
}
