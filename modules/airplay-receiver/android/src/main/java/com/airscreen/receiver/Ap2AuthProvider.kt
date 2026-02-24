package com.airscreen.receiver

import android.util.Log
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL

data class AuthResponse(
  val statusCode: Int,
  val headers: Map<String, String> = emptyMap(),
  val body: ByteArray = ByteArray(0)
)

interface Ap2AuthProvider {
  fun handle(path: String, requestHeaders: Map<String, String>, requestBody: ByteArray): AuthResponse
}

class NoOpAp2AuthProvider : Ap2AuthProvider {
  override fun handle(path: String, requestHeaders: Map<String, String>, requestBody: ByteArray): AuthResponse {
    val body = "AP2 auth core is not configured for $path".toByteArray(Charsets.UTF_8)
    return AuthResponse(
      statusCode = 501,
      headers = mapOf("Content-Type" to "text/plain"),
      body = body
    )
  }
}

class HttpProxyAp2AuthProvider(
  private val baseUrl: String
) : Ap2AuthProvider {
  companion object {
    private const val TAG = "HttpProxyAp2Auth"
    private const val CONNECT_TIMEOUT_MS = 1200
    private const val READ_TIMEOUT_MS = 2500
  }

  override fun handle(path: String, requestHeaders: Map<String, String>, requestBody: ByteArray): AuthResponse {
    val targetUrl = URL(baseUrl.trimEnd('/') + path)
    val connection = (targetUrl.openConnection() as HttpURLConnection).apply {
      requestMethod = "POST"
      connectTimeout = CONNECT_TIMEOUT_MS
      readTimeout = READ_TIMEOUT_MS
      doInput = true
      doOutput = true
      setRequestProperty("Content-Type", requestHeaders["Content-Type"] ?: "application/octet-stream")
      setRequestProperty("X-AirPlay-Path", path)
      setRequestProperty("X-AirPlay-CSeq", requestHeaders["CSeq"] ?: "1")
    }

    return try {
      connection.outputStream.use { output ->
        output.write(requestBody)
      }

      val statusCode = connection.responseCode
      val body = readStreamToBytes(connection)
      val responseHeaders = mutableMapOf<String, String>()
      connection.headerFields.forEach { (key, value) ->
        if (key != null && !value.isNullOrEmpty()) {
          responseHeaders[key] = value.first()
        }
      }

      AuthResponse(
        statusCode = statusCode,
        headers = responseHeaders,
        body = body
      )
    } catch (error: Throwable) {
      Log.w(TAG, "Failed proxy call to AP2 auth core", error)
      AuthResponse(
        statusCode = 502,
        headers = mapOf("Content-Type" to "text/plain"),
        body = "AP2 auth proxy unavailable".toByteArray(Charsets.UTF_8)
      )
    } finally {
      connection.disconnect()
    }
  }

  private fun readStreamToBytes(connection: HttpURLConnection): ByteArray {
    val stream = try {
      connection.inputStream
    } catch (_: Throwable) {
      connection.errorStream ?: return ByteArray(0)
    }

    val output = ByteArrayOutputStream()
    stream.use { input ->
      val buffer = ByteArray(4096)
      while (true) {
        val read = input.read(buffer)
        if (read <= 0) break
        output.write(buffer, 0, read)
      }
    }
    return output.toByteArray()
  }
}
