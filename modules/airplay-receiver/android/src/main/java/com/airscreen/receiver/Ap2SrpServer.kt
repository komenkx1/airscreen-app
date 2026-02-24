package com.airscreen.receiver

import java.math.BigInteger
import java.security.MessageDigest
import java.security.SecureRandom

class Ap2SrpServer(
  private val username: ByteArray,
  password: ByteArray,
  private val secureRandom: SecureRandom = SecureRandom()
) {
  companion object {
    private val N_3072 = BigInteger(
      (
        "FFFFFFFFFFFFFFFFC90FDAA22168C234C4C6628B80DC1CD129024E08" +
          "8A67CC74020BBEA63B139B22514A08798E3404DDEF9519B3CD3A431B" +
          "302B0A6DF25F14374FE1356D6D51C245E485B576625E7EC6F44C42E9" +
          "A637ED6B0BFF5CB6F406B7EDEE386BFB5A899FA5AE9F24117C4B1FE6" +
          "49286651ECE45B3DC2007CB8A163BF0598DA48361C55D39A69163FA8" +
          "FD24CF5F83655D23DCA3AD961C62F356208552BB9ED529077096966D" +
          "670C354E4ABC9804F1746C08CA18217C32905E462E36CE3BE39E772C" +
          "180E86039B2783A2EC07A28FB5C55DF06F4C52C9DE2BCBF695581718" +
          "3995497CEA956AE515D2261898FA051015728E5A8AAAC42DAD33170D" +
          "04507A33A85521ABDF1CBA64ECFB850458DBEF0A8AEA71575D060C7D" +
          "B3970F85A6E1E4C7ABF5AE8CDB0933D71E8C94E04A25619DCEE3D226" +
          "1AD2EE6BF12FFA06D98A0864D87602733EC86A64521F2B18177B200C" +
          "BBE117577A615D6C770988C0BAD946E208E24FA074E5AB3143DB5BFC" +
          "E0FD108E4B82D120A93AD2CAFFFFFFFFFFFFFFFF"
        ),
      16
    )
    private val G = BigInteger.valueOf(5L)
  }

  private val padLength = N_3072.bitLength() / 8
  private val k = hashInts(listOf(N_3072, G), pad = true)

  private val saltInt = randomInt(128)
  private val x = hashInts(
    listOf(
      saltInt,
      hashBytes(listOf(username, password), separator = byteArrayOf(':'.code.toByte()))
    )
  )
  private val v = G.modPow(x, N_3072)
  private val b = randomInt(512)
  private val B = (k.multiply(v).add(G.modPow(b, N_3072))).mod(N_3072)

  private var A = BigInteger.ZERO
  private var u = BigInteger.ZERO
  private var K = BigInteger.ZERO
  private var M1 = BigInteger.ZERO
  private var M2 = BigInteger.ZERO

  val salt: ByteArray
    get() = toUnsignedBytes(saltInt)

  val publicKey: ByteArray
    get() = toUnsignedBytes(B)

  val proof: ByteArray
    get() = toUnsignedBytes(M2)

  val sessionKey: ByteArray
    get() = toUnsignedBytes(K)

  fun setClientPublic(clientPublic: ByteArray) {
    A = BigInteger(1, clientPublic)
    u = hashInts(listOf(A, B), pad = true)
    val S = A.multiply(v.modPow(u, N_3072)).mod(N_3072).modPow(b, N_3072).mod(N_3072)
    K = hashInts(listOf(S))
    val hN = hashInts(listOf(N_3072))
    val hG = hashInts(listOf(G))
    val hU = hashBytes(listOf(username))
    // FIXED: Use salt bytes, not saltInt
    M1 = hashBytes(listOf(
      toUnsignedBytes(hN.xor(hG)),
      toUnsignedBytes(hU),
      salt,  // Use raw salt bytes, not saltInt!
      toUnsignedBytes(A),
      toUnsignedBytes(B),
      toUnsignedBytes(K)
    ))
  }

  fun verify(clientProof: ByteArray): Boolean {
    val peerM1 = BigInteger(1, clientProof)
    if (peerM1 != M1) {
      return false
    }
    M2 = hashInts(listOf(A, M1, K))
    return true
  }

  private fun randomInt(bits: Int): BigInteger {
    return BigInteger(bits, secureRandom).mod(N_3072)
  }

  private fun hashInts(values: List<BigInteger>, pad: Boolean = false): BigInteger {
    val bytes = values.map { value ->
      val raw = toUnsignedBytes(value)
      if (pad) {
        if (raw.size >= padLength) raw else ByteArray(padLength - raw.size) + raw
      } else {
        raw
      }
    }
    return hashBytes(bytes)
  }

  private fun hashBytes(
    values: List<ByteArray>,
    separator: ByteArray = ByteArray(0)
  ): BigInteger {
    val digest = MessageDigest.getInstance("SHA-512")
    values.forEachIndexed { index, value ->
      if (index > 0 && separator.isNotEmpty()) {
        digest.update(separator)
      }
      digest.update(value)
    }
    return BigInteger(1, digest.digest())
  }

  private fun toUnsignedBytes(value: BigInteger): ByteArray {
    val raw = value.toByteArray()
    return if (raw.size > 1 && raw[0] == 0.toByte()) {
      raw.copyOfRange(1, raw.size)
    } else {
      raw
    }
  }
}
