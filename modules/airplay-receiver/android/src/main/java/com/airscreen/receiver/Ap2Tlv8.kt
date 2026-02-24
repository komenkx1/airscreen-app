package com.airscreen.receiver

import java.io.ByteArrayOutputStream

data class TlvItem(
  val tag: Int,
  val value: ByteArray
)

object Ap2Tlv8 {
  object Tag {
    const val METHOD = 0
    const val IDENTIFIER = 1
    const val SALT = 2
    const val PUBLIC_KEY = 3
    const val PROOF = 4
    const val ENCRYPTED_DATA = 5
    const val STATE = 6
    const val ERROR = 7
    const val RETRY_DELAY = 8
    const val CERTIFICATE = 9
    const val SIGNATURE = 10
    const val PERMISSIONS = 11
    const val FLAGS = 19
    const val SEPARATOR = 255
  }

  object Method {
    const val PAIR_SETUP = 0
    const val PAIR_SETUP_AUTH = 1
    const val PAIR_VERIFY = 2
    const val ADD_PAIRING = 3
    const val REMOVE_PAIRING = 4
    const val LIST_PAIRINGS = 5
  }

  object State {
    const val M1 = 1
    const val M2 = 2
    const val M3 = 3
    const val M4 = 4
    const val M5 = 5
    const val M6 = 6
  }

  object Error {
    const val UNKNOWN = 1
    const val AUTHENTICATION = 2
    const val BACKOFF = 3
    const val MAX_PEERS = 4
    const val MAX_TRIES = 5
    const val UNAVAILABLE = 6
    const val BUSY = 7
  }

  object Flag {
    const val TRANSIENT = 0x00000010
    const val SPLIT = 0x01000000
  }

  fun decode(data: ByteArray): Map<Int, ByteArray> {
    val result = LinkedHashMap<Int, ByteArray>()
    var offset = 0
    while (offset + 2 <= data.size) {
      val tag = data[offset].toInt() and 0xFF
      val length = data[offset + 1].toInt() and 0xFF
      val start = offset + 2
      val end = start + length
      if (end > data.size) {
        break
      }
      val chunk = data.copyOfRange(start, end)
      val existing = result[tag]
      result[tag] = if (existing == null) {
        chunk
      } else {
        existing + chunk
      }
      offset = end
    }
    return result
  }

  fun encode(items: List<TlvItem>): ByteArray {
    val output = ByteArrayOutputStream()
    items.forEach { item ->
      var remaining = item.value
      if (remaining.isEmpty()) {
        output.write(item.tag and 0xFF)
        output.write(0)
        return@forEach
      }

      while (remaining.size > 255) {
        output.write(item.tag and 0xFF)
        output.write(255)
        output.write(remaining, 0, 255)
        remaining = remaining.copyOfRange(255, remaining.size)
      }
      output.write(item.tag and 0xFF)
      output.write(remaining.size and 0xFF)
      output.write(remaining, 0, remaining.size)
    }
    return output.toByteArray()
  }
}
