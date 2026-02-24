package com.airscreen.receiver

import android.util.Log
import java.util.concurrent.ConcurrentHashMap

/**
 * Manages AirPlay 2 sessions for transient pairing.
 * Stores session keys derived from SRP for encrypted communication.
 */
class Ap2SessionManager {
  companion object {
    private const val TAG = "Ap2SessionManager"
    private const val SESSION_TIMEOUT_MS = 300_000L // 5 minutes
    
    private const val HKDF_CONTROL_SALT = "Control-Salt"
    private const val HKDF_CONTROL_READ_INFO = "Control-Read-Encryption-Key"
    private const val HKDF_CONTROL_WRITE_INFO = "Control-Write-Encryption-Key"
  }

  data class SessionKeys(
    val readKey: ByteArray,
    val writeKey: ByteArray,
    val createdAt: Long = System.currentTimeMillis()
  ) {
    fun isExpired(): Boolean {
      return System.currentTimeMillis() - createdAt > SESSION_TIMEOUT_MS
    }
  }

  private val sessions = ConcurrentHashMap<String, SessionKeys>()

  /**
   * Create session keys from SRP session key after successful pair-setup.
   */
  fun createSessionFromSrp(sessionId: String, srpSessionKey: ByteArray) {
    val readKey = hkdf32(
      ikm = srpSessionKey,
      salt = HKDF_CONTROL_SALT,
      info = HKDF_CONTROL_READ_INFO
    )
    val writeKey = hkdf32(
      ikm = srpSessionKey,
      salt = HKDF_CONTROL_SALT,
      info = HKDF_CONTROL_WRITE_INFO
    )

    val keys = SessionKeys(readKey = readKey, writeKey = writeKey)
    sessions[sessionId] = keys
    Log.d(TAG, "Created session keys for: $sessionId")
  }

  /**
   * Get session keys for a session ID.
   */
  fun getSession(sessionId: String): SessionKeys? {
    val keys = sessions[sessionId]
    if (keys != null && keys.isExpired()) {
      Log.d(TAG, "Session expired: $sessionId")
      sessions.remove(sessionId)
      return null
    }
    return keys
  }

  /**
   * Remove a session.
   */
  fun removeSession(sessionId: String) {
    sessions.remove(sessionId)
    Log.d(TAG, "Removed session: $sessionId")
  }

  /**
   * Clean up expired sessions.
   */
  fun cleanupExpiredSessions() {
    val expired = sessions.filter { it.value.isExpired() }
    expired.keys.forEach { sessionId ->
      sessions.remove(sessionId)
      Log.d(TAG, "Cleaned up expired session: $sessionId")
    }
  }

  private fun hkdf32(ikm: ByteArray, salt: String, info: String): ByteArray {
    return Ap2Crypto.hkdfSha512(
      ikm = ikm,
      salt = salt.toByteArray(Charsets.UTF_8),
      info = info.toByteArray(Charsets.UTF_8),
      outputLength = 32
    )
  }
}
