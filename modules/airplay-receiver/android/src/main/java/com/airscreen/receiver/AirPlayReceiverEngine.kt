package com.airscreen.receiver

import android.content.Context
import android.util.Log
import android.view.Surface
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

object AirPlayReceiverEngine {
  private const val TAG = "AirPlayReceiverEngine"

  private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
  private val lock = Any()

  private var streamWidth = 1920
  private var streamHeight = 1080
  private var dropThresholdMs = 24
  private var deviceName = "AirScreen-Android"
  private var deviceId = "02:11:22:33:44:55"

  private var surface: Surface? = null
  private var decoder: H264HardwareDecoder? = null

  private var ap2AuthProxyBaseUrl: String? = null

  private var bonjourPublisher: AirPlayBonjourPublisher? = null
  private var rtspServer: RtspServer? = null
  private var rtpReceiver: H264RtpReceiver? = null

  fun start(
    context: Context,
    deviceName: String,
    deviceId: String,
    airPlayPort: Int,
    rtpPort: Int,
    streamWidth: Int,
    streamHeight: Int
  ) {
    synchronized(lock) {
      this.deviceName = deviceName
      this.deviceId = deviceId
      this.streamWidth = streamWidth.coerceAtLeast(16)
      this.streamHeight = streamHeight.coerceAtLeast(16)

      Log.d(TAG, "Starting AirPlay receiver: $deviceName ($deviceId) on ports RTSP=$airPlayPort RTP=$rtpPort")
      stopLocked()

      rtpReceiver = H264RtpReceiver(port = rtpPort) { annexBData, ptsUs ->
        decoder?.queueAnnexB(annexBData, ptsUs)
      }.also { it.start() }

      val authProvider = if (ap2AuthProxyBaseUrl.isNullOrBlank()) {
        Log.d(TAG, "Using native AP2 auth provider")
        NativeAp2AuthProvider(
          context = context,
          accessoryId = this.deviceId.replace(":", "").lowercase()
        )
      } else {
        Log.d(TAG, "Using HTTP proxy AP2 auth provider: $ap2AuthProxyBaseUrl")
        HttpProxyAp2AuthProvider(ap2AuthProxyBaseUrl!!.trim())
      }
      rtspServer = RtspServer(
        rtspPort = airPlayPort,
        rtpPort = rtpPort,
        deviceName = this.deviceName,
        deviceId = this.deviceId,
        streamInfoProvider = { Pair(this.streamWidth, this.streamHeight) },
        authProvider = authProvider
      ).also { it.start() }
      bonjourPublisher = AirPlayBonjourPublisher(
        context = context,
        deviceName = deviceName,
        deviceId = deviceId,
        airPlayPort = airPlayPort
      ).also { it.start() }

      maybeRecreateDecoderLocked()
      Log.d(TAG, "AirPlay receiver started successfully")
    }
  }

  fun stop() {
    synchronized(lock) {
      stopLocked()
      surface = null
      decoder?.stop()
      decoder = null
    }
  }

  fun attachSurface(newSurface: Surface, width: Int, height: Int) {
    synchronized(lock) {
      streamWidth = width.coerceAtLeast(16)
      streamHeight = height.coerceAtLeast(16)
      surface = newSurface
      maybeRecreateDecoderLocked()
    }
  }

  fun detachSurface(oldSurface: Surface?) {
    synchronized(lock) {
      if (oldSurface != null && oldSurface != surface) {
        return
      }
      surface = null
      decoder?.stop()
      decoder = null
    }
  }

  fun updateStreamSize(width: Int, height: Int) {
    synchronized(lock) {
      streamWidth = width.coerceAtLeast(16)
      streamHeight = height.coerceAtLeast(16)
      maybeRecreateDecoderLocked()
    }
  }

  fun setDropThresholdMs(value: Int) {
    synchronized(lock) {
      dropThresholdMs = value.coerceIn(8, 80)
      decoder?.updateDropThresholdMs(dropThresholdMs)
    }
  }

  fun configureAp2AuthProxy(baseUrl: String?) {
    synchronized(lock) {
      ap2AuthProxyBaseUrl = baseUrl?.trim()
    }
  }

  fun sendTouch(host: String, port: Int, eventType: Int, normalizedX: Float, normalizedY: Float) {
    ioScope.launch {
      TouchUdpSender.send(
        host = host,
        port = port,
        eventType = eventType,
        normalizedX = normalizedX,
        normalizedY = normalizedY
      )
    }
  }

  private fun maybeRecreateDecoderLocked() {
    val currentSurface = surface
    if (currentSurface == null) {
      Log.w(TAG, "Cannot create decoder: surface not attached yet")
      return
    }
    decoder?.stop()
    Log.d(TAG, "Creating H264 decoder: ${streamWidth}x${streamHeight}")
    decoder = H264HardwareDecoder(
      outputSurface = currentSurface,
      width = streamWidth,
      height = streamHeight,
      initialDropThresholdMs = dropThresholdMs
    )
    decoder?.start()
  }

  private fun stopLocked() {
    try {
      rtpReceiver?.stop()
    } catch (error: Throwable) {
      Log.w(TAG, "Failed to stop RTP receiver", error)
    } finally {
      rtpReceiver = null
    }

    try {
      rtspServer?.stop()
    } catch (error: Throwable) {
      Log.w(TAG, "Failed to stop RTSP server", error)
    } finally {
      rtspServer = null
    }

    try {
      bonjourPublisher?.stop()
    } catch (error: Throwable) {
      Log.w(TAG, "Failed to stop Bonjour publisher", error)
    } finally {
      bonjourPublisher = null
    }
  }
}
