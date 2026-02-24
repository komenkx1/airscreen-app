package com.airscreen.receiver

import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.nio.ByteBuffer
import java.nio.ByteOrder

object TouchUdpSender {
  private const val PROTOCOL_VERSION: Byte = 1
  private const val PACKET_SIZE = 16

  private val socket: DatagramSocket by lazy {
    DatagramSocket().apply {
      sendBufferSize = 64 * 1024
    }
  }

  fun send(host: String, port: Int, eventType: Int, normalizedX: Float, normalizedY: Float) {
    val payload = ByteBuffer.allocate(PACKET_SIZE)
      .order(ByteOrder.BIG_ENDIAN)
      .put(PROTOCOL_VERSION)
      .put(eventType.toByte())
      .putShort(0)
      .putFloat(normalizedX.coerceIn(0f, 1f))
      .putFloat(normalizedY.coerceIn(0f, 1f))
      .putInt((System.currentTimeMillis() and 0xFFFFFFFF).toInt())
      .array()

    val address = InetAddress.getByName(host)
    val packet = DatagramPacket(payload, payload.size, address, port)
    socket.send(packet)
  }
}
