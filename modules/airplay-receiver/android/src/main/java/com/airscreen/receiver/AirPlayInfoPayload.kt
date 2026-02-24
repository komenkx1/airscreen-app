package com.airscreen.receiver

object AirPlayInfoPayload {
  fun buildXml(
    deviceName: String,
    deviceId: String,
    streamWidth: Int,
    streamHeight: Int
  ): ByteArray {
    val escapedName = xmlEscape(deviceName)
    val escapedDeviceId = xmlEscape(deviceId)
    val features = AirPlayCapabilities.featureMask()
    val statusFlags = AirPlayCapabilities.statusFlagMask()
    val payload = """
      <?xml version="1.0" encoding="UTF-8"?>
      <!DOCTYPE plist PUBLIC "-//Apple//DTD PLIST 1.0//EN" "http://www.apple.com/DTDs/PropertyList-1.0.dtd">
      <plist version="1.0">
      <dict>
        <key>name</key><string>$escapedName</string>
        <key>deviceID</key><string>$escapedDeviceId</string>
        <key>features</key><integer>$features</integer>
        <key>statusFlags</key><integer>$statusFlags</integer>
        <key>model</key><string>AppleTV6,2</string>
        <key>sourceVersion</key><string>366.0</string>
        <key>pi</key><string>${escapedDeviceId.replace(":", "").lowercase()}</string>
        <key>audioLatencies</key>
        <array>
          <dict>
            <key>type</key><string>default</string>
            <key>audioType</key><string>media</string>
            <key>inputLatencyMicros</key><integer>0</integer>
            <key>outputLatencyMicros</key><integer>0</integer>
          </dict>
        </array>
        <key>displays</key>
        <array>
          <dict>
            <key>features</key><integer>14</integer>
            <key>height</key><integer>$streamHeight</integer>
            <key>heightPhysical</key><integer>$streamHeight</integer>
            <key>heightPixels</key><integer>$streamHeight</integer>
            <key>maxFPS</key><integer>60</integer>
            <key>overscanned</key><false/>
            <key>refreshRate</key><real>60.0</real>
            <key>rotation</key><integer>0</integer>
            <key>uuid</key><string>e8fbe8d1-2020-4d4f-aba8-3d6f9c8fbb52</string>
            <key>width</key><integer>$streamWidth</integer>
            <key>widthPhysical</key><integer>$streamWidth</integer>
            <key>widthPixels</key><integer>$streamWidth</integer>
          </dict>
        </array>
      </dict>
      </plist>
    """.trimIndent()

    return payload.toByteArray(Charsets.UTF_8)
  }

  private fun xmlEscape(value: String): String {
    return value
      .replace("&", "&amp;")
      .replace("<", "&lt;")
      .replace(">", "&gt;")
      .replace("\"", "&quot;")
      .replace("'", "&apos;")
  }
}
