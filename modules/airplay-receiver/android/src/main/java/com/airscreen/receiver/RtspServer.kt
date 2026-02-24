package com.airscreen.receiver

import android.util.Log
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketTimeoutException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.concurrent.thread

private data class RtspResponse(
  val statusCode: Int,
  val headers: Map<String, String> = emptyMap(),
  val body: ByteArray = ByteArray(0)
)

/**
 * Wrapper so RtspServer can read/write either plain or encrypted streams
 * without changing the rest of the logic.
 */
private interface RtspChannel {
  fun readLine(): String?
  fun readBytes(length: Int): ByteArray?
  fun writeResponse(data: ByteArray)
}

/**
 * Plain-text channel: standard buffered streams.
 */
private class PlainChannel(
  private val input: BufferedInputStream,
  private val output: BufferedOutputStream
) : RtspChannel {

  override fun readLine(): String? {
    val buffer = ByteArrayOutputStream(256)
    while (true) {
      val b = input.read()
      if (b == -1) return if (buffer.size() == 0) null else buffer.toString(Charsets.UTF_8.name())
      if (b == '\n'.code) break
      if (b != '\r'.code) buffer.write(b)
    }
    return buffer.toString(Charsets.UTF_8.name())
  }

  override fun readBytes(length: Int): ByteArray? {
    val data = ByteArray(length)
    var offset = 0
    while (offset < length) {
      val read = input.read(data, offset, length - offset)
      if (read < 0) return null
      offset += read
    }
    return data
  }

  override fun writeResponse(data: ByteArray) {
    output.write(data)
    output.flush()
  }
}

/**
 * Encrypted channel: wraps streams with ChaCha20-Poly1305 framing.
 *
 * Frame format (matches Apple's AirPlay 2 spec):
 *   [2 bytes LE: payload length][ciphertext][16 bytes: poly1305 tag]
 *
 * The 2-byte length is used as AAD (Additional Authenticated Data).
 * Nonce: 4 zero bytes + 8-byte little-endian counter.
 */
private class EncryptedChannel(
  private val rawInput: InputStream,
  private val rawOutput: OutputStream,
  private val readKey: ByteArray,
  private val writeKey: ByteArray
) : RtspChannel {

  private var readCounter = 0L
  private var writeCounter = 0L

  // Buffer for decrypted data not yet consumed by readLine() / readBytes()
  private val decryptedBuffer = ByteArrayOutputStream()
  private var bufferPos = 0

  private fun ensureBuffered(): Boolean {
    if (bufferPos < decryptedBuffer.size()) return true

    // Read next encrypted frame
    val lenBytes = ByteArray(2)
    if (!readFully(rawInput, lenBytes)) return false

    val payloadLen = ByteBuffer.wrap(lenBytes).order(ByteOrder.LITTLE_ENDIAN).short.toInt() and 0xFFFF
    val frameData = ByteArray(payloadLen + 16) // payload + tag
    if (!readFully(rawInput, frameData)) return false

    val nonce = buildNonce(readCounter++)
    val plain = Ap2Crypto.chacha20Poly1305Decrypt(
      key = readKey,
      nonce = nonce,
      cipherTextWithTag = frameData
    ) ?: run {
      Log.e("EncryptedChannel", "Decryption failed at counter ${readCounter - 1}")
      return false
    }

    decryptedBuffer.reset()
    decryptedBuffer.write(plain)
    bufferPos = 0
    return true
  }

  private fun readByte(): Int {
    if (!ensureBuffered()) return -1
    val bytes = decryptedBuffer.toByteArray()
    return if (bufferPos < bytes.size) bytes[bufferPos++].toInt() and 0xFF else -1
  }

  override fun readLine(): String? {
    val line = ByteArrayOutputStream(256)
    while (true) {
      val b = readByte()
      if (b == -1) return if (line.size() == 0) null else line.toString(Charsets.UTF_8.name())
      if (b == '\n'.code) break
      if (b != '\r'.code) line.write(b)
    }
    return line.toString(Charsets.UTF_8.name())
  }

  override fun readBytes(length: Int): ByteArray? {
    val result = ByteArray(length)
    for (i in 0 until length) {
      val b = readByte()
      if (b == -1) return null
      result[i] = b.toByte()
    }
    return result
  }

  override fun writeResponse(data: ByteArray) {
    // Encrypt in one block (responses are typically small)
    val nonce = buildNonce(writeCounter++)
    val encrypted = Ap2Crypto.chacha20Poly1305Encrypt(
      key = writeKey,
      nonce = nonce,
      plainText = data
    )
    // encrypted = ciphertext + 16-byte tag
    val payloadLen = encrypted.size - 16
    val lenBytes = ByteBuffer.allocate(2).order(ByteOrder.LITTLE_ENDIAN).putShort(payloadLen.toShort()).array()
    rawOutput.write(lenBytes)
    rawOutput.write(encrypted)
    rawOutput.flush()
  }

  private fun buildNonce(counter: Long): ByteArray {
    val nonce = ByteArray(12)
    ByteBuffer.wrap(nonce, 4, 8).order(ByteOrder.LITTLE_ENDIAN).putLong(counter)
    return nonce
  }

  private fun readFully(stream: InputStream, buf: ByteArray): Boolean {
    var offset = 0
    while (offset < buf.size) {
      val read = stream.read(buf, offset, buf.size - offset)
      if (read < 0) return false
      offset += read
    }
    return true
  }
}

class RtspServer(
  private val rtspPort: Int,
  private val rtpPort: Int,
  private val deviceName: String,
  private val deviceId: String,
  private val streamInfoProvider: () -> Pair<Int, Int>,
  private val authProvider: Ap2AuthProvider
) {
  companion object {
    private const val TAG = "RtspServer"
  }

  @Volatile
  private var running = false

  private var serverSocket: ServerSocket? = null
  private var serverThread: Thread? = null

  fun start() {
    if (running) return
    running = true
    serverThread = thread(start = true, name = "AirPlay-RTSP-$rtspPort") {
      runServer()
    }
  }

  fun stop() {
    running = false
    serverSocket?.close()
    try { serverThread?.join(500) } catch (_: InterruptedException) { }
    serverThread = null
  }

  private fun runServer() {
    try {
      serverSocket = ServerSocket(rtspPort).apply {
        soTimeout = 1000
        reuseAddress = true
      }
      Log.d(TAG, "RTSP server started on port $rtspPort")
    } catch (error: Throwable) {
      Log.e(TAG, "Failed to start RTSP server on port $rtspPort", error)
      return
    }

    while (running) {
      try {
        val client = serverSocket?.accept() ?: break
        Log.d(TAG, "RTSP client connected from ${client.remoteSocketAddress}")
        thread(start = true, name = "AirPlay-Client") { handleClient(client) }
      } catch (_: SocketTimeoutException) {
      } catch (error: Throwable) {
        if (running) Log.w(TAG, "RTSP accept error", error)
      }
    }
  }

  private fun handleClient(client: Socket) {
    client.use { socket ->
      socket.soTimeout = 30000
      val rawInput = socket.getInputStream()
      val rawOutput = socket.getOutputStream()
      val bufferedInput = BufferedInputStream(rawInput)
      val bufferedOutput = BufferedOutputStream(rawOutput)

      // Start with plain-text channel
      var channel: RtspChannel = PlainChannel(bufferedInput, bufferedOutput)
      var encrypted = false

      var sessionId = "1"
      var requestCount = 0

      while (running && !socket.isClosed) {
        val requestLine = try {
          channel.readLine()
        } catch (e: Exception) {
          Log.d(TAG, "Connection read error after $requestCount requests: ${e.message}")
          break
        }

        if (requestLine == null) {
          Log.d(TAG, "Client disconnected after $requestCount requests")
          break
        }
        if (requestLine.isBlank()) continue

        requestCount++
        val parts = requestLine.split(" ", limit = 3)
        if (parts.size < 2) break
        val method = parts[0].uppercase()
        val uri = parts[1]
        Log.d(TAG, "RTSP #$requestCount [${if (encrypted) "ENC" else "PLAIN"}]: $method $uri")

        val headers = LinkedHashMap<String, String>()
        while (true) {
          val headerLine = channel.readLine()
          if (headerLine == null || headerLine.isBlank()) break
          val sep = headerLine.indexOf(':')
          if (sep > 0) {
            headers[headerLine.substring(0, sep).trim()] = headerLine.substring(sep + 1).trim()
          }
        }

        val contentLength = headers["Content-Length"]?.toIntOrNull()?.coerceAtLeast(0) ?: 0
        val body: ByteArray
        if (contentLength > 0) {
          val read = channel.readBytes(contentLength)
          if (read == null) {
            Log.w(TAG, "Failed to read body ($contentLength bytes)")
            break
          }
          body = read
        } else {
          body = ByteArray(0)
        }

        val cSeq = headers["CSeq"] ?: "1"
        val response = buildResponse(method, uri, headers, body, sessionId)

        val nextSession = response.headers["Session"]
        if (!nextSession.isNullOrBlank()) sessionId = nextSession

        Log.d(TAG, "RTSP Response: $method $uri -> ${response.statusCode}")

        // Build raw response bytes
        val responseBytes = buildResponseBytes(cSeq, response)
        channel.writeResponse(responseBytes)

        // ---------------------------------------------------------------
        // CRITICAL: After successfully sending pair-verify M4, the Mac
        // expects ALL subsequent bytes on this socket to be encrypted.
        // Switch the channel to encrypted mode immediately after flush.
        // ---------------------------------------------------------------
        if (!encrypted && isAuthPath(uri)) {
          val nativeAuth = authProvider as? NativeAp2AuthProvider
          val keys = nativeAuth?.consumePendingControlKeys()
          if (keys != null) {
            Log.d(TAG, "Switching to ENCRYPTED channel (readKey=${keys.readKey.size}B, writeKey=${keys.writeKey.size}B)")
            channel = EncryptedChannel(
              rawInput = bufferedInput,
              rawOutput = bufferedOutput,
              readKey = keys.readKey,
              writeKey = keys.writeKey
            )
            encrypted = true
          }
        }

        if (method == "TEARDOWN") break
      }
    }
  }

  private fun buildResponse(
    method: String,
    uri: String,
    headers: Map<String, String>,
    body: ByteArray,
    currentSessionId: String
  ): RtspResponse {
    val route = uri.substringBefore('?')

    return when {
      method == "OPTIONS" -> RtspResponse(
        statusCode = 200,
        headers = mapOf("Public" to "OPTIONS, ANNOUNCE, SETUP, RECORD, FLUSH, TEARDOWN, GET_PARAMETER, SET_PARAMETER")
      )

      method == "GET" && route == "/info" -> {
        val (streamWidth, streamHeight) = streamInfoProvider.invoke()
        val payload = AirPlayInfoPayload.buildXml(
          deviceName = deviceName,
          deviceId = deviceId,
          streamWidth = streamWidth,
          streamHeight = streamHeight
        )
        RtspResponse(statusCode = 200, headers = mapOf("Content-Type" to "text/x-apple-plist+xml"), body = payload)
      }

      method == "POST" && isAuthPath(route) -> {
        val authResult = authProvider.handle(route, headers, body)
        Log.d(TAG, "Auth $route -> ${authResult.statusCode}")
        RtspResponse(statusCode = authResult.statusCode, headers = authResult.headers, body = authResult.body)
      }

      method == "POST" && (route == "/command" || route == "/feedback" || route == "/audioMode") ->
        RtspResponse(statusCode = 200)

      method == "ANNOUNCE" -> RtspResponse(statusCode = 200)

      method == "SETUP" -> {
        val setupSession = (System.currentTimeMillis() % 100000).toString()
        val transportHeader = headers["Transport"] ?: ""
        val transportResponse = if (transportHeader.contains("RTP/AVP/TCP", ignoreCase = true)) {
          "RTP/AVP/TCP;unicast;interleaved=0-1;mode=record"
        } else {
          "RTP/AVP/UDP;unicast;server_port=$rtpPort-${rtpPort + 1};mode=record"
        }
        RtspResponse(statusCode = 200, headers = mapOf("Session" to setupSession, "Transport" to transportResponse))
      }

      method == "RECORD" || method == "FLUSH" || method == "GET_PARAMETER" || method == "SET_PARAMETER" ->
        RtspResponse(statusCode = 200, headers = mapOf("Session" to currentSessionId))

      method == "TEARDOWN" ->
        RtspResponse(statusCode = 200, headers = mapOf("Session" to currentSessionId))

      else -> RtspResponse(statusCode = 501)
    }
  }

  private fun isAuthPath(uri: String): Boolean {
    return uri == "/pair-setup" ||
      uri == "/pair-verify" ||
      uri == "/fp-setup" ||
      uri == "/fp-setup2" ||
      uri == "/auth-setup" ||
      uri == "/pair-pin-start" ||
      uri == "/pair-add" ||
      uri == "/pair-remove" ||
      uri == "/pair-list"
  }

  /**
   * Build the raw bytes of an RTSP response (headers + body).
   * This is separate from writing so both plain and encrypted channels
   * can use the same builder.
   */
  private fun buildResponseBytes(cSeq: String, response: RtspResponse): ByteArray {
    val sb = StringBuilder()
    sb.append("RTSP/1.0 ").append(response.statusCode).append(" ").append(statusText(response.statusCode)).append("\r\n")
    sb.append("CSeq: ").append(cSeq).append("\r\n")
    sb.append("Server: AirTunes/366.0\r\n")
    response.headers.forEach { (key, value) ->
      if (!key.equals("CSeq", ignoreCase = true) && !key.equals("Content-Length", ignoreCase = true)) {
        sb.append(key).append(": ").append(value).append("\r\n")
      }
    }
    sb.append("Content-Length: ").append(response.body.size).append("\r\n")
    sb.append("\r\n")

    val headerBytes = sb.toString().toByteArray(Charsets.UTF_8)
    return if (response.body.isEmpty()) headerBytes else headerBytes + response.body
  }

  private fun statusText(statusCode: Int) = when (statusCode) {
    200 -> "OK"
    400 -> "Bad Request"
    401 -> "Unauthorized"
    404 -> "Not Found"
    501 -> "Not Implemented"
    502 -> "Bad Gateway"
    else -> "Error"
  }
}