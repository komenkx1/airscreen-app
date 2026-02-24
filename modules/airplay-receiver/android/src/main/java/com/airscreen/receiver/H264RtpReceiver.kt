package com.airscreen.receiver

import android.util.Log
import java.io.ByteArrayOutputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.SocketTimeoutException
import kotlin.concurrent.thread

class H264RtpReceiver(
  private val port: Int,
  private val onAnnexBFrame: (ByteArray, Long) -> Unit
) {
  companion object {
    private const val TAG = "H264RtpReceiver"
    private const val RTP_HEADER_LENGTH = 12
    private const val H264_CLOCK_RATE = 90_000L
  }

  @Volatile
  private var running = false

  private var socket: DatagramSocket? = null
  private var receiveThread: Thread? = null

  private val fuBuffer = ByteArrayOutputStream(256 * 1024)
  private var fuTimestamp = -1

  fun start() {
    if (running) return
    running = true
    receiveThread = thread(start = true, name = "AirPlay-RTP-$port") { receiveLoop() }
  }

  fun stop() {
    running = false
    socket?.close()
    try {
      receiveThread?.join(500)
    } catch (_: InterruptedException) {
    }
    receiveThread = null
    fuBuffer.reset()
  }

  private fun receiveLoop() {
    try {
      val datagramSocket = DatagramSocket(port).apply {
        soTimeout = 800
        receiveBufferSize = 1024 * 1024
        reuseAddress = true
      }
      socket = datagramSocket
      Log.d(TAG, "RTP receiver started on port $port")
    } catch (error: Throwable) {
      Log.e(TAG, "Failed to start RTP receiver on port $port", error)
      return
    }

    val packetBuffer = ByteArray(2048)
    val packet = DatagramPacket(packetBuffer, packetBuffer.size)
    var firstPacketReceived = false

    while (running) {
      try {
        socket?.receive(packet)
        if (!firstPacketReceived) {
          Log.d(TAG, "First RTP packet received from ${packet.address}:${packet.port}")
          firstPacketReceived = true
        }
        handlePacket(packet.data, packet.length)
      } catch (_: SocketTimeoutException) {
      } catch (error: Throwable) {
        if (running) {
          Log.w(TAG, "RTP receive error", error)
        }
      }
    }
  }

  private fun handlePacket(data: ByteArray, length: Int) {
    if (length < RTP_HEADER_LENGTH) return

    val csrcCount = data[0].toInt() and 0x0F
    val hasExtension = (data[0].toInt() and 0x10) != 0
    val payloadType = data[1].toInt() and 0x7F
    if (payloadType != 96 && payloadType != 97) return

    var payloadOffset = RTP_HEADER_LENGTH + (csrcCount * 4)
    if (payloadOffset >= length) return

    if (hasExtension) {
      if (payloadOffset + 4 > length) return
      val extensionLengthInWords =
        ((data[payloadOffset + 2].toInt() and 0xFF) shl 8) or (data[payloadOffset + 3].toInt() and 0xFF)
      payloadOffset += 4 + (extensionLengthInWords * 4)
      if (payloadOffset >= length) return
    }

    val timestamp = readUInt32(data, 4)
    val nalHeader = data[payloadOffset].toInt() and 0xFF
    val nalType = nalHeader and 0x1F

    when {
      nalType in 1..23 -> {
        val annexB = ByteArray(4 + (length - payloadOffset))
        annexB[0] = 0
        annexB[1] = 0
        annexB[2] = 0
        annexB[3] = 1
        System.arraycopy(data, payloadOffset, annexB, 4, length - payloadOffset)
        onAnnexBFrame(annexB, rtpTimestampToPtsUs(timestamp))
      }

      nalType == 28 -> {
        handleFragmentationUnitA(
          data = data,
          length = length,
          payloadOffset = payloadOffset,
          timestamp = timestamp
        )
      }
    }
  }

  private fun handleFragmentationUnitA(data: ByteArray, length: Int, payloadOffset: Int, timestamp: Int) {
    if (payloadOffset + 2 > length) return

    val fuIndicator = data[payloadOffset].toInt() and 0xFF
    val fuHeader = data[payloadOffset + 1].toInt() and 0xFF
    val isStart = (fuHeader and 0x80) != 0
    val isEnd = (fuHeader and 0x40) != 0
    val nalType = fuHeader and 0x1F
    val reconstructedNalHeader = (fuIndicator and 0xE0) or nalType
    val fragmentOffset = payloadOffset + 2
    val fragmentLength = length - fragmentOffset
    if (fragmentLength <= 0) return

    if (isStart) {
      fuBuffer.reset()
      fuTimestamp = timestamp
      fuBuffer.write(byteArrayOf(0, 0, 0, 1, reconstructedNalHeader.toByte()))
      fuBuffer.write(data, fragmentOffset, fragmentLength)
      return
    }

    if (timestamp != fuTimestamp) {
      fuBuffer.reset()
      fuTimestamp = -1
      return
    }

    fuBuffer.write(data, fragmentOffset, fragmentLength)
    if (isEnd) {
      onAnnexBFrame(fuBuffer.toByteArray(), rtpTimestampToPtsUs(timestamp))
      fuBuffer.reset()
      fuTimestamp = -1
    }
  }

  private fun readUInt32(data: ByteArray, offset: Int): Int {
    return ((data[offset].toInt() and 0xFF) shl 24) or
      ((data[offset + 1].toInt() and 0xFF) shl 16) or
      ((data[offset + 2].toInt() and 0xFF) shl 8) or
      (data[offset + 3].toInt() and 0xFF)
  }

  private fun rtpTimestampToPtsUs(timestamp: Int): Long {
    val normalized = timestamp.toLong() and 0xFFFFFFFFL
    return (normalized * 1_000_000L) / H264_CLOCK_RATE
  }
}
