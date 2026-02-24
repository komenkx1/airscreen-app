package com.airscreen.receiver

object AirPlayCapabilities {
  private val featureBits = intArrayOf(
    0,   // Video
    1,   // Photo
    7,   // Screen mirroring
    9,   // Audio
    11,  // AudioRedundant
    12,  // FairPlay SAP v2.5
    14,  // Authentication4 (FairPlay)
    19,  // AudioFormat2 (AP2 required)
    20,  // AudioFormat3 (AP2 required)
    30,  // RAOP on same port
    38,  // SupportsCoreUtilsPairingAndEncryption
    42,  // SupportsScreenMultiCodec
    43,  // SupportsSystemPairing
    46,  // SupportsHKPairingAndAccessControl
    48,  // SupportsTransientPairing
    52   // SupportsSetPeersExtendedMessage
  )

  private val statusFlagBits = intArrayOf(
    2 // Audio cable attached (common value used by receivers)
  )

  fun featureMask(): Long = maskFromBits(featureBits)

  fun statusFlagMask(): Int = maskFromBits(statusFlagBits).toInt()

  fun featureTxtValue(): String {
    val mask = featureMask()
    val low = mask and 0xFFFFFFFFL
    val high = (mask ushr 32) and 0xFFFFFFFFL
    return "0x${low.toString(16)},0x${high.toString(16)}"
  }

  private fun maskFromBits(bits: IntArray): Long {
    var mask = 0L
    bits.forEach { bit ->
      if (bit in 0..62) {
        mask = mask or (1L shl bit)
      }
    }
    return mask
  }
}
