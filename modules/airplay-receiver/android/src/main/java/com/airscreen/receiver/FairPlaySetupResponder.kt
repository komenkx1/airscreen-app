package com.airscreen.receiver

object FairPlaySetupResponder {
  private const val VERSION_INDEX = 4
  private const val TYPE_INDEX = 5
  private const val SEQ_INDEX = 6
  private const val MODE_INDEX = 14
  private const val SETUP_MESSAGE_TYPE = 1
  private const val SETUP_SEQ_1 = 1
  private const val SETUP_SEQ_3 = 3
  private const val SETUP_SEQ_3_SUFFIX_SIZE = 20

  private val replyMessages = arrayOf(
    hexToBytes("46504c59030102000000008202000f9f3f9e0a2521dbdf312ab2bfb29e8d232b6376a8c818701d22ae93d82737feaf9db4fdf41c2dba9d1f49caaabf6591ac1f7bc6f7e0663d21afe01565953eab81f418ceed095adb7c3d0e254909a79831d49c3982973434facb42c63a1cd911a6fe941a8a6d4a743b46c3a7649e44c78955e49d8155009549c4e2f7a3f6d5ba"),
    hexToBytes("46504c5903010200000000820201cf32a25714b2524f8aa0ad7af164e37bcf4424e200047efc0ad67afcd95ded1c2730bb591b962ed63a9c4ded88ba8fc78de64d91ccfd5c7b56da88e31f5cceafc7431995a01665a54e1939d25b94db64b9e45d8d063e1e6af07e9656162b0efa404275ea5a44d9591c7256b9fbe6513898b80227721988571650942ad946688a"),
    hexToBytes("46504c5903010200000000820202c169a352eeed35b18cdd9c58d64f16c1519a89eb5317bd0d4336cd68f638ff9d016a5b52b7fa9216b2b65482c78444118121a2c7fed83db7119e9182aad7d18c7063e2a457555910af9e0efc76347d164043807f581ee4fbe42ca9dedc1b5eb2a3aa3d2ecd59e7eee70b3629f22afd161d877353ddb99adc8e07006e56f850ce"),
    hexToBytes("46504c59030102000000008202039001e1727e0f57f9f5880db104a6257a23f5cfff1abbe1e93045251afb97eb9fc0011ebe0f3a81df5b691d76acb2f7a5c708e3d328f56bb39dbde5f29c8a17f481487e3ae863c678325422e6f78e166d18aa7fd636258bce28726f661f738893ce44311e4be6c0535193e5ef72e8686233729c227d820c999445d89246c8c359")
  )

  private val setupSeq3Header = hexToBytes("46504c590301040000000014")

  fun respond(request: ByteArray): ByteArray? {
    if (request.size <= MODE_INDEX) return null
    if ((request[VERSION_INDEX].toInt() and 0xFF) != 3) return null

    val messageType = request[TYPE_INDEX].toInt() and 0xFF
    val sequence = request[SEQ_INDEX].toInt() and 0xFF
    if (messageType != SETUP_MESSAGE_TYPE) return null

    return when (sequence) {
      SETUP_SEQ_1 -> {
        val mode = request[MODE_INDEX].toInt() and 0xFF
        replyMessages.getOrNull(mode)
      }

      SETUP_SEQ_3 -> {
        if (request.size < SETUP_SEQ_3_SUFFIX_SIZE) {
          null
        } else {
          setupSeq3Header + request.copyOfRange(
            request.size - SETUP_SEQ_3_SUFFIX_SIZE,
            request.size
          )
        }
      }

      else -> null
    }
  }

  private fun hexToBytes(value: String): ByteArray {
    val clean = value.trim().replace(" ", "").replace("\n", "")
    require(clean.length % 2 == 0) { "Hex string length must be even" }
    return ByteArray(clean.length / 2) { index ->
      clean.substring(index * 2, index * 2 + 2).toInt(16).toByte()
    }
  }
}
