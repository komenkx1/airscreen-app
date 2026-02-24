package com.airscreen.receiver

import android.util.Log
import java.io.InputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Encrypted socket wrapper for AirPlay 2 transient pairing.
 * Handles ChaCha20-Poly1305 encryption/decryption with session keys.
 */
class Ap2EncryptedSocket(
  private val inputStream: InputStream,
  private val outputStream: OutputStream,
  private val readKey: ByteArray,
  private val writeKey: ByteArray
) {
  companion object {
    private const val TAG = "Ap2EncryptedSocket"
    private const val BLOCK_SIZE = 1024
    private const val TAG_SIZE = 16
  }

  private var readCounter = 0L
  private var writeCounter = 0L

  /**
   * Read encrypted data from socket.
   * Format: [2-byte length][encrypted data][16-byte tag]
   */
  fun readEncrypted(): ByteArray? {
    try {
      // Read 2-byte length prefix
      val lengthBytes = ByteArray(2)
      if (!readFully(lengthBytes)) {
        Log.w(TAG, "Failed to read length prefix")
        return null
      }

      val length = ByteBuffer.wrap(lengthBytes).order(ByteOrder.LITTLE_ENDIAN).short.toInt() and 0xFFFF
      if (length == 0 || length > 65535) {
        Log.w(TAG, "Invalid encrypted block length: $length")
        return null
      }

      // Read encrypted data + tag
      val encryptedWithTag = ByteArray(length + TAG_SIZE)
      if (!readFully(encryptedWithTag)) {
        Log.w(TAG, "Failed to read encrypted data")
        return null
      }

      // Decrypt
      val nonce = buildNonce(readCounter++)
      val plaintext = Ap2Crypto.chacha20Poly1305Decrypt(
        key = readKey,
        nonce = nonce,
        cipherTextWithTag = encryptedWithTag
      )

      if (plaintext == null) {
        Log.e(TAG, "Decryption failed for block")
        return null
      }

      return plaintext
    } catch (e: Exception) {
      Log.e(TAG, "Error reading encrypted data", e)
      return null
    }
  }

  /**
   * Write encrypted data to socket.
   * Format: [2-byte length][encrypted data][16-byte tag]
   */
  fun writeEncrypted(data: ByteArray) {
    try {
      val nonce = buildNonce(writeCounter++)
      val encryptedWithTag = Ap2Crypto.chacha20Poly1305Encrypt(
        key = writeKey,
        nonce = nonce,
        plainText = data
      )

      // Write length prefix (little-endian)
      val length = encryptedWithTag.size - TAG_SIZE
      val lengthBytes = ByteBuffer.allocate(2)
        .order(ByteOrder.LITTLE_ENDIAN)
        .putShort(length.toShort())
        .array()

      outputStream.write(lengthBytes)
      outputStream.write(encryptedWithTag)
      outputStream.flush()
    } catch (e: Exception) {
      Log.e(TAG, "Error writing encrypted data", e)
      throw e
    }
  }

  private fun buildNonce(counter: Long): ByteArray {
    // Nonce is 12 bytes: 4 bytes zero + 8 bytes counter (little-endian)
    val nonce = ByteArray(12)
    ByteBuffer.wrap(nonce, 4, 8)
      .order(ByteOrder.LITTLE_ENDIAN)
      .putLong(counter)
    return nonce
  }

  private fun readFully(buffer: ByteArray): Boolean {
    var offset = 0
    while (offset < buffer.size) {
      val read = inputStream.read(buffer, offset, buffer.size - offset)
      if (read < 0) return false
      offset += read
    }
    return true
  }
}
