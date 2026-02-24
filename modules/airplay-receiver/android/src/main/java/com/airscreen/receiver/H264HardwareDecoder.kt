package com.airscreen.receiver

import android.media.MediaCodec
import android.media.MediaFormat
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.util.Log
import android.view.Surface
import java.util.concurrent.ConcurrentLinkedQueue

private data class EncodedSample(
  val data: ByteArray,
  val ptsUs: Long
)

class H264HardwareDecoder(
  private val outputSurface: Surface,
  private val width: Int,
  private val height: Int,
  initialDropThresholdMs: Int
) {
  companion object {
    private const val TAG = "H264HardwareDecoder"
    private const val MIME_TYPE = MediaFormat.MIMETYPE_VIDEO_AVC
    private const val MAX_QUEUED_SAMPLES = 6
  }

  private val pendingSamples = ConcurrentLinkedQueue<EncodedSample>()
  private val availableInputIndexes = ConcurrentLinkedQueue<Int>()

  @Volatile
  private var dropThresholdUs = initialDropThresholdMs.toLong().coerceAtLeast(8L) * 1000L

  private var firstRtpPtsUs: Long = Long.MIN_VALUE
  private var firstMonoPtsUs: Long = 0L

  private var codec: MediaCodec? = null
  private var callbackThread: HandlerThread? = null
  private var callbackHandler: Handler? = null

  @Volatile
  private var started = false

  fun start() {
    if (started) return

    val thread = HandlerThread("AirPlay-H264Decoder")
    thread.start()
    callbackThread = thread
    callbackHandler = Handler(thread.looper)

    val format = MediaFormat.createVideoFormat(MIME_TYPE, width, height).apply {
      safeSetInteger(this, MediaFormat.KEY_MAX_INPUT_SIZE, 0)
      safeSetInteger(this, MediaFormat.KEY_PRIORITY, 0)
      safeSetInteger(this, MediaFormat.KEY_FRAME_RATE, 60)
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        safeSetInteger(this, "low-latency", 1)
      }
    }

    codec = MediaCodec.createDecoderByType(MIME_TYPE).also { mediaCodec ->
      mediaCodec.setCallback(codecCallback, callbackHandler)
      mediaCodec.configure(format, outputSurface, null, 0)
      mediaCodec.start()
    }
    started = true
  }

  fun stop() {
    if (!started) return

    started = false
    pendingSamples.clear()
    availableInputIndexes.clear()
    firstRtpPtsUs = Long.MIN_VALUE
    firstMonoPtsUs = 0L

    try {
      codec?.stop()
    } catch (error: Throwable) {
      Log.w(TAG, "Decoder stop failed", error)
    }

    try {
      codec?.release()
    } catch (error: Throwable) {
      Log.w(TAG, "Decoder release failed", error)
    }
    codec = null

    callbackThread?.quitSafely()
    callbackThread = null
    callbackHandler = null
  }

  fun updateDropThresholdMs(value: Int) {
    dropThresholdUs = value.coerceIn(8, 80).toLong() * 1000L
  }

  fun queueAnnexB(data: ByteArray, ptsUs: Long) {
    if (!started || data.isEmpty()) return

    while (pendingSamples.size >= MAX_QUEUED_SAMPLES) {
      pendingSamples.poll()
    }

    val normalizedPtsUs = normalizePresentationTimeUs(ptsUs)
    pendingSamples.add(EncodedSample(data = data, ptsUs = normalizedPtsUs))
    drainInputBuffers()
  }

  @Synchronized
  private fun normalizePresentationTimeUs(rawPtsUs: Long): Long {
    val nowUs = System.nanoTime() / 1000L
    if (rawPtsUs <= 0L) {
      return nowUs
    }

    if (firstRtpPtsUs == Long.MIN_VALUE) {
      firstRtpPtsUs = rawPtsUs
      firstMonoPtsUs = nowUs
      return nowUs
    }

    val deltaUs = (rawPtsUs - firstRtpPtsUs).coerceAtLeast(0L)
    return firstMonoPtsUs + deltaUs
  }

  private fun safeSetInteger(format: MediaFormat, key: String, value: Int) {
    try {
      format.setInteger(key, value)
    } catch (_: Throwable) {
    }
  }

  @Synchronized
  private fun drainInputBuffers() {
    val mediaCodec = codec ?: return
    while (true) {
      val inputIndex = availableInputIndexes.poll() ?: break
      val sample = pendingSamples.poll()
      if (sample == null) {
        availableInputIndexes.add(inputIndex)
        break
      }

      val inputBuffer = mediaCodec.getInputBuffer(inputIndex)
      if (inputBuffer == null) {
        continue
      }

      if (sample.data.size > inputBuffer.capacity()) {
        continue
      }

      inputBuffer.clear()
      inputBuffer.put(sample.data)
      mediaCodec.queueInputBuffer(inputIndex, 0, sample.data.size, sample.ptsUs, 0)
    }
  }

  private val codecCallback = object : MediaCodec.Callback() {
    override fun onInputBufferAvailable(codec: MediaCodec, index: Int) {
      availableInputIndexes.add(index)
      drainInputBuffers()
    }

    override fun onOutputBufferAvailable(codec: MediaCodec, index: Int, info: MediaCodec.BufferInfo) {
      if ((info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0) {
        codec.releaseOutputBuffer(index, false)
        return
      }

      val nowUs = System.nanoTime() / 1000L
      val lateUs = nowUs - info.presentationTimeUs
      val shouldRender = lateUs <= dropThresholdUs
      codec.releaseOutputBuffer(index, shouldRender)
    }

    override fun onOutputFormatChanged(codec: MediaCodec, format: MediaFormat) {
      Log.d(TAG, "Decoder output format changed: $format")
    }

    override fun onError(codec: MediaCodec, e: MediaCodec.CodecException) {
      Log.e(TAG, "Decoder error: ${e.diagnosticInfo}", e)
    }
  }
}
