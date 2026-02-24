package com.airscreen.receiver

import android.content.Context
import android.util.Base64
import android.util.Log
import org.json.JSONArray
import org.json.JSONObject
import java.security.SecureRandom

private data class PairingEntry(
  val identifier: ByteArray,
  val ltpk: ByteArray,
  val permissions: Byte
)

private data class PairSetupSession(
  val srpServer: Ap2SrpServer,
  val transient: Boolean,
  val flags: ByteArray?
)

private data class PairVerifySession(
  val clientPublicKey: ByteArray,
  val accessoryEphemeralKeyPair: X25519KeyPair,
  val sharedSecret: ByteArray,
  val sessionKey: ByteArray
)

/**
 * Holds the control channel encryption keys after a successful pair-verify.
 * RtspServer polls this after sending the pair-verify M4 response.
 */
data class ControlChannelKeys(
  val readKey: ByteArray,
  val writeKey: ByteArray
)

class NativeAp2AuthProvider(
  context: Context,
  accessoryId: String,
  private val setupCode: String = DEFAULT_SETUP_CODE,
  private val sessionManager: Ap2SessionManager = Ap2SessionManager()
) : Ap2AuthProvider {
  companion object {
    private const val TAG = "NativeAp2Auth"
    private const val PREFS_NAME = "airscreen_ap2_auth"
    private const val PREF_ACCESSORY_LTSK = "accessory_ltsk"
    private const val PREF_PAIRINGS_JSON = "pairings_json"
    private const val DEFAULT_SETUP_CODE = "3939"

    private const val CT_PAIRING_TLV8 = "application/pairing+tlv8"
    private const val CT_BINARY = "application/octet-stream"

    private const val HKDF_PAIR_SETUP_ENCRYPT_SALT = "Pair-Setup-Encrypt-Salt"
    private const val HKDF_PAIR_SETUP_ENCRYPT_INFO = "Pair-Setup-Encrypt-Info"
    private const val HKDF_PAIR_SETUP_CONTROLLER_SIGN_SALT = "Pair-Setup-Controller-Sign-Salt"
    private const val HKDF_PAIR_SETUP_CONTROLLER_SIGN_INFO = "Pair-Setup-Controller-Sign-Info"
    private const val HKDF_PAIR_SETUP_ACCESSORY_SIGN_SALT = "Pair-Setup-Accessory-Sign-Salt"
    private const val HKDF_PAIR_SETUP_ACCESSORY_SIGN_INFO = "Pair-Setup-Accessory-Sign-Info"

    private const val HKDF_PAIR_VERIFY_ENCRYPT_SALT = "Pair-Verify-Encrypt-Salt"
    private const val HKDF_PAIR_VERIFY_ENCRYPT_INFO = "Pair-Verify-Encrypt-Info"
    private const val HKDF_CONTROL_SALT = "Control-Salt"
    private const val HKDF_CONTROL_READ_INFO = "Control-Read-Encryption-Key"
    private const val HKDF_CONTROL_WRITE_INFO = "Control-Write-Encryption-Key"

    private val NONCE_PS_MSG_05 = "PS-Msg05".toByteArray(Charsets.UTF_8)
    private val NONCE_PS_MSG_06 = "PS-Msg06".toByteArray(Charsets.UTF_8)
    private val NONCE_PV_MSG_02 = "PV-Msg02".toByteArray(Charsets.UTF_8)
    private val NONCE_PV_MSG_03 = "PV-Msg03".toByteArray(Charsets.UTF_8)

    private const val JSON_ID = "id"
    private const val JSON_LTPK = "ltpk"
    private const val JSON_PERMISSIONS = "permissions"

    private const val PERMISSION_USER: Byte = 0
    private const val PERMISSION_ADMIN: Byte = 1
  }

  private val lock = Any()
  private val secureRandom = SecureRandom()
  private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

  private val pairingStore = LinkedHashMap<String, PairingEntry>()

  private val accessoryPairingId = normalizeAccessoryId(accessoryId).toByteArray(Charsets.UTF_8)
  private var accessoryLtsk: ByteArray = loadOrCreateAccessoryLtsk()
  private var accessoryLtpk: ByteArray = Ap2Crypto.ed25519PublicKey(accessoryLtsk)

  private var pairSetupSession: PairSetupSession? = null
  private var pairVerifySession: PairVerifySession? = null

  // Pending control channel keys waiting to be consumed by RtspServer
  // after pair-verify M4 is sent.
  @Volatile
  private var pendingControlKeys: ControlChannelKeys? = null

  init {
    loadPairingsFromPrefs()
  }

  fun getSessionManager(): Ap2SessionManager = sessionManager

  /**
   * Called by RtspServer immediately after sending the pair-verify M4 response.
   * Returns the control channel keys and clears them so they can only be consumed once.
   */
  fun consumePendingControlKeys(): ControlChannelKeys? {
    synchronized(lock) {
      val keys = pendingControlKeys
      pendingControlKeys = null
      return keys
    }
  }

  override fun handle(path: String, requestHeaders: Map<String, String>, requestBody: ByteArray): AuthResponse {
    synchronized(lock) {
      Log.d(TAG, "AP2 auth request: $path")
      return try {
        when (path) {
          "/pair-setup" -> handlePairSetup(requestHeaders, requestBody)
          "/pair-verify" -> handlePairVerify(requestHeaders, requestBody)
          "/pair-add" -> handlePairAdd(requestHeaders, requestBody)
          "/pair-remove" -> handlePairRemove(requestHeaders, requestBody)
          "/pair-list" -> handlePairList(requestHeaders, requestBody)
          "/pair-pin-start" -> success(contentType = contentTypeOf(requestHeaders, CT_BINARY))
          "/fp-setup", "/fp-setup2" -> handleFairPlaySetup(requestHeaders, requestBody)
          "/auth-setup" -> handleAuthSetup(requestHeaders, requestBody)
          else -> AuthResponse(
            statusCode = 404,
            headers = mapOf("Content-Type" to "text/plain"),
            body = "Unknown AP2 auth path: $path".toByteArray(Charsets.UTF_8)
          )
        }
      } catch (error: Throwable) {
        Log.w(TAG, "AP2 auth handler failed on $path", error)
        AuthResponse(
          statusCode = 500,
          headers = mapOf("Content-Type" to "text/plain"),
          body = "AP2 native auth error".toByteArray(Charsets.UTF_8)
        )
      }
    }
  }

  private fun handlePairSetup(requestHeaders: Map<String, String>, requestBody: ByteArray): AuthResponse {
    val contentType = contentTypeOf(requestHeaders, CT_PAIRING_TLV8)
    val request = Ap2Tlv8.decode(requestBody)
    val state = tlvByte(request, Ap2Tlv8.Tag.STATE)
      ?: return tlvErrorResponse(Ap2Tlv8.State.M2, Ap2Tlv8.Error.UNKNOWN, contentType)

    Log.d(TAG, "Pair-Setup state: M$state (body size: ${requestBody.size} bytes)")
    return when (state) {
      Ap2Tlv8.State.M1 -> handlePairSetupM1(request, contentType)
      Ap2Tlv8.State.M3 -> handlePairSetupM3(request, contentType)
      Ap2Tlv8.State.M5 -> handlePairSetupM5(request, contentType)
      else -> tlvErrorResponse(Ap2Tlv8.State.M2, Ap2Tlv8.Error.UNKNOWN, contentType)
    }
  }

  private fun handlePairSetupM1(request: Map<Int, ByteArray>, contentType: String): AuthResponse {
    val method = tlvByte(request, Ap2Tlv8.Tag.METHOD)
    if (method != null && method != Ap2Tlv8.Method.PAIR_SETUP && method != Ap2Tlv8.Method.PAIR_SETUP_AUTH) {
      return tlvErrorResponse(Ap2Tlv8.State.M2, Ap2Tlv8.Error.UNKNOWN, contentType)
    }

    val flagsRaw = request[Ap2Tlv8.Tag.FLAGS]
    val flagsValue = flagsRaw?.let(::bytesToIntBigEndian) ?: 0
    val transient = (flagsValue and Ap2Tlv8.Flag.TRANSIENT) != 0

    Log.d(TAG, "Pair-Setup M1: Starting SRP, transient=$transient")

    val srpServer = Ap2SrpServer(
      username = "Pair-Setup".toByteArray(Charsets.UTF_8),
      password = setupCode.toByteArray(Charsets.UTF_8),
      secureRandom = secureRandom
    )
    pairSetupSession = PairSetupSession(
      srpServer = srpServer,
      transient = transient,
      flags = flagsRaw
    )

    val responseItems = mutableListOf(
      TlvItem(Ap2Tlv8.Tag.STATE, byteArrayOf(Ap2Tlv8.State.M2.toByte())),
      TlvItem(Ap2Tlv8.Tag.SALT, srpServer.salt),
      TlvItem(Ap2Tlv8.Tag.PUBLIC_KEY, srpServer.publicKey)
    )
    flagsRaw?.let {
      responseItems.add(TlvItem(Ap2Tlv8.Tag.FLAGS, it))
    }

    return tlvResponse(responseItems, contentType)
  }

  private fun handlePairSetupM3(request: Map<Int, ByteArray>, contentType: String): AuthResponse {
    val session = pairSetupSession
      ?: return tlvErrorResponse(Ap2Tlv8.State.M4, Ap2Tlv8.Error.BUSY, contentType)

    val clientPublic = request[Ap2Tlv8.Tag.PUBLIC_KEY]
      ?: return tlvErrorResponse(Ap2Tlv8.State.M4, Ap2Tlv8.Error.AUTHENTICATION, contentType)

    val clientProof = request[Ap2Tlv8.Tag.PROOF]
      ?: return tlvErrorResponse(Ap2Tlv8.State.M4, Ap2Tlv8.Error.AUTHENTICATION, contentType)

    session.srpServer.setClientPublic(clientPublic)
    val verified = session.srpServer.verify(clientProof)
    if (!verified) {
      Log.w(TAG, "Pair-Setup M3: SRP verification FAILED")
      pairSetupSession = null
      return tlvErrorResponse(Ap2Tlv8.State.M4, Ap2Tlv8.Error.AUTHENTICATION, contentType)
    }

    Log.d(TAG, "Pair-Setup M3: SRP verification SUCCESS, transient=${session.transient}")

    // For transient pairing (screen mirroring), control channel stays plain text.
    // Encryption only activates after pair-verify (X25519 shared secret).
    if (session.transient) {
      Log.d(TAG, "Pair-Setup M3: Transient pairing complete — staying plain text")
      pairSetupSession = null
    }

    // MUST echo back FLAGS in M4 — Mac won't send ANNOUNCE without this
    val m4Items = mutableListOf(
      TlvItem(Ap2Tlv8.Tag.STATE, byteArrayOf(Ap2Tlv8.State.M4.toByte())),
      TlvItem(Ap2Tlv8.Tag.PROOF, session.srpServer.proof)
    )
    session.flags?.let { m4Items.add(TlvItem(Ap2Tlv8.Tag.FLAGS, it)) }

    return tlvResponse(m4Items, contentType)
  }

  private fun handlePairSetupM5(request: Map<Int, ByteArray>, contentType: String): AuthResponse {
    val session = pairSetupSession
      ?: return tlvErrorResponse(Ap2Tlv8.State.M6, Ap2Tlv8.Error.AUTHENTICATION, contentType)

    val encryptedPayload = request[Ap2Tlv8.Tag.ENCRYPTED_DATA]
      ?: return tlvErrorResponse(Ap2Tlv8.State.M6, Ap2Tlv8.Error.AUTHENTICATION, contentType)

    val setupEncryptKey = hkdf32(
      ikm = session.srpServer.sessionKey,
      salt = HKDF_PAIR_SETUP_ENCRYPT_SALT,
      info = HKDF_PAIR_SETUP_ENCRYPT_INFO
    )

    val plainSubTlv = Ap2Crypto.chacha20Poly1305Decrypt(
      key = setupEncryptKey,
      nonce = NONCE_PS_MSG_05,
      cipherTextWithTag = encryptedPayload
    ) ?: return tlvErrorResponse(Ap2Tlv8.State.M6, Ap2Tlv8.Error.AUTHENTICATION, contentType)

    val decoded = Ap2Tlv8.decode(plainSubTlv)
    val controllerId = decoded[Ap2Tlv8.Tag.IDENTIFIER]
      ?: return tlvErrorResponse(Ap2Tlv8.State.M6, Ap2Tlv8.Error.AUTHENTICATION, contentType)
    val controllerLtpk = decoded[Ap2Tlv8.Tag.PUBLIC_KEY]
      ?: return tlvErrorResponse(Ap2Tlv8.State.M6, Ap2Tlv8.Error.AUTHENTICATION, contentType)
    val controllerSignature = decoded[Ap2Tlv8.Tag.SIGNATURE]
      ?: return tlvErrorResponse(Ap2Tlv8.State.M6, Ap2Tlv8.Error.AUTHENTICATION, contentType)

    val controllerX = hkdf32(
      ikm = session.srpServer.sessionKey,
      salt = HKDF_PAIR_SETUP_CONTROLLER_SIGN_SALT,
      info = HKDF_PAIR_SETUP_CONTROLLER_SIGN_INFO
    )

    val controllerInfo = controllerX + controllerId + controllerLtpk
    if (!Ap2Crypto.ed25519Verify(controllerLtpk, controllerInfo, controllerSignature)) {
      pairSetupSession = null
      return tlvErrorResponse(Ap2Tlv8.State.M6, Ap2Tlv8.Error.AUTHENTICATION, contentType)
    }

    putPairing(PairingEntry(identifier = controllerId, ltpk = controllerLtpk, permissions = PERMISSION_ADMIN))

    val accessoryX = hkdf32(
      ikm = session.srpServer.sessionKey,
      salt = HKDF_PAIR_SETUP_ACCESSORY_SIGN_SALT,
      info = HKDF_PAIR_SETUP_ACCESSORY_SIGN_INFO
    )
    val accessoryInfo = accessoryX + accessoryPairingId + accessoryLtpk
    val accessorySignature = Ap2Crypto.ed25519Sign(accessoryLtsk, accessoryInfo)

    val responseSubTlv = Ap2Tlv8.encode(
      listOf(
        TlvItem(Ap2Tlv8.Tag.IDENTIFIER, accessoryPairingId),
        TlvItem(Ap2Tlv8.Tag.PUBLIC_KEY, accessoryLtpk),
        TlvItem(Ap2Tlv8.Tag.SIGNATURE, accessorySignature)
      )
    )

    val encryptedResponse = Ap2Crypto.chacha20Poly1305Encrypt(
      key = setupEncryptKey,
      nonce = NONCE_PS_MSG_06,
      plainText = responseSubTlv
    )

    pairSetupSession = null
    Log.d(TAG, "Pair-Setup M5: Pairing complete, M6 sent")

    return tlvResponse(
      listOf(
        TlvItem(Ap2Tlv8.Tag.STATE, byteArrayOf(Ap2Tlv8.State.M6.toByte())),
        TlvItem(Ap2Tlv8.Tag.ENCRYPTED_DATA, encryptedResponse)
      ),
      contentType
    )
  }

  private fun handlePairVerify(requestHeaders: Map<String, String>, requestBody: ByteArray): AuthResponse {
    val contentType = contentTypeOf(requestHeaders, CT_PAIRING_TLV8)
    val request = Ap2Tlv8.decode(requestBody)
    val state = tlvByte(request, Ap2Tlv8.Tag.STATE)
      ?: return tlvErrorResponse(Ap2Tlv8.State.M2, Ap2Tlv8.Error.UNKNOWN, contentType)

    Log.d(TAG, "Pair-Verify state: M$state")
    return when (state) {
      Ap2Tlv8.State.M1 -> handlePairVerifyM1(request, contentType)
      Ap2Tlv8.State.M3 -> handlePairVerifyM3(request, contentType)
      else -> tlvErrorResponse(Ap2Tlv8.State.M2, Ap2Tlv8.Error.UNKNOWN, contentType)
    }
  }

  private fun handlePairVerifyM1(request: Map<Int, ByteArray>, contentType: String): AuthResponse {
    val clientPublicKey = request[Ap2Tlv8.Tag.PUBLIC_KEY]
      ?: return tlvErrorResponse(Ap2Tlv8.State.M2, Ap2Tlv8.Error.AUTHENTICATION, contentType)

    val accessoryEphemeral = Ap2Crypto.generateX25519KeyPair(secureRandom)
    val sharedSecret = Ap2Crypto.x25519SharedSecret(
      privateKey = accessoryEphemeral.privateKey,
      peerPublicKey = clientPublicKey
    )
    val sessionKey = hkdf32(sharedSecret, HKDF_PAIR_VERIFY_ENCRYPT_SALT, HKDF_PAIR_VERIFY_ENCRYPT_INFO)

    val accessoryInfo = accessoryEphemeral.publicKey + accessoryPairingId + clientPublicKey
    val accessorySignature = Ap2Crypto.ed25519Sign(accessoryLtsk, accessoryInfo)
    val subTlv = Ap2Tlv8.encode(
      listOf(
        TlvItem(Ap2Tlv8.Tag.IDENTIFIER, accessoryPairingId),
        TlvItem(Ap2Tlv8.Tag.SIGNATURE, accessorySignature)
      )
    )
    val encrypted = Ap2Crypto.chacha20Poly1305Encrypt(key = sessionKey, nonce = NONCE_PV_MSG_02, plainText = subTlv)

    pairVerifySession = PairVerifySession(
      clientPublicKey = clientPublicKey,
      accessoryEphemeralKeyPair = accessoryEphemeral,
      sharedSecret = sharedSecret,
      sessionKey = sessionKey
    )

    Log.d(TAG, "Pair-Verify M1: M2 sent")
    return tlvResponse(
      listOf(
        TlvItem(Ap2Tlv8.Tag.STATE, byteArrayOf(Ap2Tlv8.State.M2.toByte())),
        TlvItem(Ap2Tlv8.Tag.PUBLIC_KEY, accessoryEphemeral.publicKey),
        TlvItem(Ap2Tlv8.Tag.ENCRYPTED_DATA, encrypted)
      ),
      contentType
    )
  }

  private fun handlePairVerifyM3(request: Map<Int, ByteArray>, contentType: String): AuthResponse {
    val session = pairVerifySession
      ?: return tlvErrorResponse(Ap2Tlv8.State.M4, Ap2Tlv8.Error.AUTHENTICATION, contentType)

    val encryptedPayload = request[Ap2Tlv8.Tag.ENCRYPTED_DATA]
      ?: return tlvErrorResponse(Ap2Tlv8.State.M4, Ap2Tlv8.Error.AUTHENTICATION, contentType)

    val plainSubTlv = Ap2Crypto.chacha20Poly1305Decrypt(
      key = session.sessionKey,
      nonce = NONCE_PV_MSG_03,
      cipherTextWithTag = encryptedPayload
    ) ?: return tlvErrorResponse(Ap2Tlv8.State.M4, Ap2Tlv8.Error.AUTHENTICATION, contentType)

    val decoded = Ap2Tlv8.decode(plainSubTlv)
    val controllerId = decoded[Ap2Tlv8.Tag.IDENTIFIER]
      ?: return tlvErrorResponse(Ap2Tlv8.State.M4, Ap2Tlv8.Error.AUTHENTICATION, contentType)
    val controllerSignature = decoded[Ap2Tlv8.Tag.SIGNATURE]
      ?: return tlvErrorResponse(Ap2Tlv8.State.M4, Ap2Tlv8.Error.AUTHENTICATION, contentType)

    val pairing = getPairing(controllerId)
    if (pairing == null) {
      Log.w(TAG, "Pair-Verify M3: No pairing for ${controllerId.toString(Charsets.UTF_8)}")
      pairVerifySession = null
      return tlvErrorResponse(Ap2Tlv8.State.M4, Ap2Tlv8.Error.AUTHENTICATION, contentType)
    }

    val controllerInfo = session.clientPublicKey + controllerId + session.accessoryEphemeralKeyPair.publicKey
    if (!Ap2Crypto.ed25519Verify(pairing.ltpk, controllerInfo, controllerSignature)) {
      Log.w(TAG, "Pair-Verify M3: Signature verification FAILED")
      pairVerifySession = null
      return tlvErrorResponse(Ap2Tlv8.State.M4, Ap2Tlv8.Error.AUTHENTICATION, contentType)
    }

    // Derive control channel encryption keys from the X25519 shared secret.
    // These MUST be set before the M4 response is written to the socket,
    // because the Mac will immediately start sending encrypted data after M4.
    val readKey = hkdf32(session.sharedSecret, HKDF_CONTROL_SALT, HKDF_CONTROL_READ_INFO)
    val writeKey = hkdf32(session.sharedSecret, HKDF_CONTROL_SALT, HKDF_CONTROL_WRITE_INFO)
    pendingControlKeys = ControlChannelKeys(readKey = readKey, writeKey = writeKey)

    pairVerifySession = null
    Log.d(TAG, "Pair-Verify M3: SUCCESS — control keys ready for encryption")

    return tlvResponse(
      listOf(TlvItem(Ap2Tlv8.Tag.STATE, byteArrayOf(Ap2Tlv8.State.M4.toByte()))),
      contentType
    )
  }

  private fun handlePairAdd(requestHeaders: Map<String, String>, requestBody: ByteArray): AuthResponse {
    val contentType = contentTypeOf(requestHeaders, CT_PAIRING_TLV8)
    val request = Ap2Tlv8.decode(requestBody)

    val state = tlvByte(request, Ap2Tlv8.Tag.STATE)
    val method = tlvByte(request, Ap2Tlv8.Tag.METHOD)
    if (state != Ap2Tlv8.State.M1 || (method != null && method != Ap2Tlv8.Method.ADD_PAIRING)) {
      return tlvErrorResponse(Ap2Tlv8.State.M2, Ap2Tlv8.Error.UNKNOWN, contentType)
    }

    val identifier = request[Ap2Tlv8.Tag.IDENTIFIER]
      ?: return tlvErrorResponse(Ap2Tlv8.State.M2, Ap2Tlv8.Error.UNKNOWN, contentType)
    val ltpk = request[Ap2Tlv8.Tag.PUBLIC_KEY]
      ?: return tlvErrorResponse(Ap2Tlv8.State.M2, Ap2Tlv8.Error.UNKNOWN, contentType)
    val permissions = request[Ap2Tlv8.Tag.PERMISSIONS]?.firstOrNull() ?: PERMISSION_USER

    val existing = getPairing(identifier)
    if (existing != null && !existing.ltpk.contentEquals(ltpk)) {
      return tlvErrorResponse(Ap2Tlv8.State.M2, Ap2Tlv8.Error.UNKNOWN, contentType)
    }

    putPairing(PairingEntry(identifier = identifier, ltpk = ltpk, permissions = permissions))
    return tlvResponse(listOf(TlvItem(Ap2Tlv8.Tag.STATE, byteArrayOf(Ap2Tlv8.State.M2.toByte()))), contentType)
  }

  private fun handlePairRemove(requestHeaders: Map<String, String>, requestBody: ByteArray): AuthResponse {
    val contentType = contentTypeOf(requestHeaders, CT_PAIRING_TLV8)
    val request = Ap2Tlv8.decode(requestBody)

    val state = tlvByte(request, Ap2Tlv8.Tag.STATE)
    val method = tlvByte(request, Ap2Tlv8.Tag.METHOD)
    if (state != Ap2Tlv8.State.M1 || (method != null && method != Ap2Tlv8.Method.REMOVE_PAIRING)) {
      return tlvErrorResponse(Ap2Tlv8.State.M2, Ap2Tlv8.Error.UNKNOWN, contentType)
    }

    val identifier = request[Ap2Tlv8.Tag.IDENTIFIER]
      ?: return tlvErrorResponse(Ap2Tlv8.State.M2, Ap2Tlv8.Error.UNKNOWN, contentType)

    removePairing(identifier)
    return tlvResponse(listOf(TlvItem(Ap2Tlv8.Tag.STATE, byteArrayOf(Ap2Tlv8.State.M2.toByte()))), contentType)
  }

  private fun handlePairList(requestHeaders: Map<String, String>, requestBody: ByteArray): AuthResponse {
    val contentType = contentTypeOf(requestHeaders, CT_PAIRING_TLV8)
    val request = Ap2Tlv8.decode(requestBody)

    val state = tlvByte(request, Ap2Tlv8.Tag.STATE)
    val method = tlvByte(request, Ap2Tlv8.Tag.METHOD)
    if (state != Ap2Tlv8.State.M1 || (method != null && method != Ap2Tlv8.Method.LIST_PAIRINGS)) {
      return tlvErrorResponse(Ap2Tlv8.State.M2, Ap2Tlv8.Error.UNKNOWN, contentType)
    }

    val responseItems = mutableListOf(TlvItem(Ap2Tlv8.Tag.STATE, byteArrayOf(Ap2Tlv8.State.M2.toByte())))
    pairingStore.values.forEachIndexed { index, entry ->
      if (index > 0) responseItems.add(TlvItem(Ap2Tlv8.Tag.SEPARATOR, ByteArray(0)))
      responseItems.add(TlvItem(Ap2Tlv8.Tag.IDENTIFIER, entry.identifier))
      responseItems.add(TlvItem(Ap2Tlv8.Tag.PUBLIC_KEY, entry.ltpk))
      responseItems.add(TlvItem(Ap2Tlv8.Tag.PERMISSIONS, byteArrayOf(entry.permissions)))
    }
    return tlvResponse(responseItems, contentType)
  }

  private fun handleFairPlaySetup(requestHeaders: Map<String, String>, requestBody: ByteArray): AuthResponse {
    val contentType = contentTypeOf(requestHeaders, CT_BINARY)
    val responseBody = FairPlaySetupResponder.respond(requestBody)
    return if (responseBody != null) success(body = responseBody, contentType = contentType)
    else success(contentType = contentType)
  }

  private fun handleAuthSetup(requestHeaders: Map<String, String>, requestBody: ByteArray): AuthResponse {
    val contentType = contentTypeOf(requestHeaders, CT_BINARY)
    val maybeFairPlay = FairPlaySetupResponder.respond(requestBody)
    return if (maybeFairPlay != null) success(body = maybeFairPlay, contentType = contentType)
    else success(contentType = contentType)
  }

  private fun success(body: ByteArray = ByteArray(0), contentType: String): AuthResponse {
    return AuthResponse(statusCode = 200, headers = mapOf("Content-Type" to contentType), body = body)
  }

  private fun tlvResponse(items: List<TlvItem>, contentType: String): AuthResponse {
    return success(body = Ap2Tlv8.encode(items), contentType = contentType)
  }

  private fun tlvErrorResponse(state: Int, error: Int, contentType: String): AuthResponse {
    return tlvResponse(
      items = listOf(
        TlvItem(Ap2Tlv8.Tag.STATE, byteArrayOf(state.toByte())),
        TlvItem(Ap2Tlv8.Tag.ERROR, byteArrayOf(error.toByte()))
      ),
      contentType = contentType
    )
  }

  private fun tlvByte(request: Map<Int, ByteArray>, tag: Int): Int? {
    return request[tag]?.firstOrNull()?.toInt()?.and(0xFF)
  }

  private fun hkdf32(ikm: ByteArray, salt: String, info: String): ByteArray {
    return Ap2Crypto.hkdfSha512(
      ikm = ikm,
      salt = salt.toByteArray(Charsets.UTF_8),
      info = info.toByteArray(Charsets.UTF_8),
      outputLength = 32
    )
  }

  private fun contentTypeOf(headers: Map<String, String>, fallback: String): String {
    return headers.entries
      .firstOrNull { it.key.equals("Content-Type", ignoreCase = true) }
      ?.value?.takeIf { it.isNotBlank() }
      ?: fallback
  }

  private fun normalizeAccessoryId(raw: String): String {
    val cleaned = raw.lowercase().replace("[^a-z0-9]".toRegex(), "").ifBlank { randomHex(12) }
    return cleaned
  }

  private fun randomHex(length: Int): String {
    val bytes = ByteArray((length + 1) / 2)
    secureRandom.nextBytes(bytes)
    return bytes.joinToString("") { "%02x".format(it.toInt() and 0xFF) }.take(length)
  }

  private fun loadOrCreateAccessoryLtsk(): ByteArray {
    val stored = prefs.getString(PREF_ACCESSORY_LTSK, null)
    if (!stored.isNullOrBlank()) {
      decodeBase64(stored)?.let { if (it.size == 32) return it }
    }
    val generated = Ap2Crypto.generateEd25519PrivateKey(secureRandom)
    prefs.edit().putString(PREF_ACCESSORY_LTSK, encodeBase64(generated)).apply()
    return generated
  }

  private fun loadPairingsFromPrefs() {
    pairingStore.clear()
    val raw = prefs.getString(PREF_PAIRINGS_JSON, null) ?: return
    try {
      val array = JSONArray(raw)
      for (index in 0 until array.length()) {
        val item = array.optJSONObject(index) ?: continue
        val id = decodeBase64(item.optString(JSON_ID, "")) ?: continue
        val ltpk = decodeBase64(item.optString(JSON_LTPK, "")) ?: continue
        if (id.isEmpty() || ltpk.size != 32) continue
        val permissions = item.optInt(JSON_PERMISSIONS, PERMISSION_USER.toInt()).toByte()
        pairingStore[pairingKey(id)] = PairingEntry(identifier = id, ltpk = ltpk, permissions = permissions)
      }
      Log.d(TAG, "Loaded ${pairingStore.size} pairings")
    } catch (error: Throwable) {
      Log.w(TAG, "Failed to load pairings", error)
      pairingStore.clear()
    }
  }

  private fun savePairingsToPrefs() {
    val array = JSONArray()
    pairingStore.values.forEach { entry ->
      array.put(
        JSONObject()
          .put(JSON_ID, encodeBase64(entry.identifier))
          .put(JSON_LTPK, encodeBase64(entry.ltpk))
          .put(JSON_PERMISSIONS, entry.permissions.toInt() and 0xFF)
      )
    }
    prefs.edit().putString(PREF_PAIRINGS_JSON, array.toString()).apply()
  }

  private fun getPairing(identifier: ByteArray): PairingEntry? {
    return pairingStore[pairingKey(identifier)]
  }

  private fun putPairing(entry: PairingEntry) {
    val key = pairingKey(entry.identifier)
    Log.d(TAG, "Saving pairing: ${entry.identifier.toString(Charsets.UTF_8)}")
    pairingStore[key] = entry
    savePairingsToPrefs()
  }

  private fun removePairing(identifier: ByteArray) {
    pairingStore.remove(pairingKey(identifier))
    savePairingsToPrefs()
  }

  private fun pairingKey(identifier: ByteArray) = encodeBase64(identifier)

  private fun encodeBase64(value: ByteArray) = Base64.encodeToString(value, Base64.NO_WRAP)

  private fun decodeBase64(value: String): ByteArray? {
    if (value.isBlank()) return null
    return try { Base64.decode(value, Base64.DEFAULT) } catch (_: Throwable) { null }
  }

  private fun bytesToIntBigEndian(value: ByteArray): Int {
    var result = 0
    val start = (value.size - 4).coerceAtLeast(0)
    for (index in start until value.size) {
      result = (result shl 8) or (value[index].toInt() and 0xFF)
    }
    return result
  }
}