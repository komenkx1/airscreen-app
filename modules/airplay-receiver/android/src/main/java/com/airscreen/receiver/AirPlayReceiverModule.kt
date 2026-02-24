package com.airscreen.receiver

import expo.modules.kotlin.modules.Module
import expo.modules.kotlin.modules.ModuleDefinition

class AirPlayReceiverModule : Module() {
  override fun definition() = ModuleDefinition {
    Name("AirPlayReceiver")

    View(AirPlayReceiverView::class) {
      Prop("streamWidth") { view: AirPlayReceiverView, width: Int ->
        view.setStreamWidth(width)
      }

      Prop("streamHeight") { view: AirPlayReceiverView, height: Int ->
        view.setStreamHeight(height)
      }

      Prop("dropThresholdMs") { view: AirPlayReceiverView, value: Int ->
        view.setDropThresholdMs(value)
      }
    }

    AsyncFunction("startReceiver") { deviceName: String, deviceId: String, airPlayPort: Int, rtpPort: Int, width: Int, height: Int ->
      val context = appContext.reactContext?.applicationContext
        ?: throw IllegalStateException("React context is not available yet")

      AirPlayReceiverEngine.start(
        context = context,
        deviceName = deviceName,
        deviceId = deviceId,
        airPlayPort = airPlayPort,
        rtpPort = rtpPort,
        streamWidth = width,
        streamHeight = height
      )
    }

    Function("stopReceiver") {
      AirPlayReceiverEngine.stop()
    }

    Function("setFrameDropThresholdMs") { value: Int ->
      AirPlayReceiverEngine.setDropThresholdMs(value)
    }

    AsyncFunction("sendTouchToMac") { host: String, port: Int, eventType: Int, normalizedX: Double, normalizedY: Double ->
      AirPlayReceiverEngine.sendTouch(
        host = host,
        port = port,
        eventType = eventType,
        normalizedX = normalizedX.toFloat(),
        normalizedY = normalizedY.toFloat()
      )
    }

    Function("configureAp2AuthProxy") { rawBaseUrl: Any? ->
      val normalizedBaseUrl = when (rawBaseUrl) {
        is String -> rawBaseUrl
        is Map<*, *> -> {
          (rawBaseUrl["baseUrl"] as? String) ?: (rawBaseUrl["url"] as? String)
        }

        else -> null
      }
      AirPlayReceiverEngine.configureAp2AuthProxy(normalizedBaseUrl)
    }
  }
}
