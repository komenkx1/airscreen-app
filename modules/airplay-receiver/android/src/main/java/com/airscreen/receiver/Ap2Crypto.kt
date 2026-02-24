package com.airscreen.receiver

import org.bouncycastle.crypto.InvalidCipherTextException
import org.bouncycastle.crypto.agreement.X25519Agreement
import org.bouncycastle.crypto.modes.ChaCha20Poly1305
import org.bouncycastle.crypto.params.AEADParameters
import org.bouncycastle.crypto.params.Ed25519PrivateKeyParameters
import org.bouncycastle.crypto.params.Ed25519PublicKeyParameters
import org.bouncycastle.crypto.params.KeyParameter
import org.bouncycastle.crypto.params.X25519PrivateKeyParameters
import org.bouncycastle.crypto.params.X25519PublicKeyParameters
import org.bouncycastle.crypto.signers.Ed25519Signer
import java.io.ByteArrayOutputStream
import java.security.SecureRandom
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

data class X25519KeyPair(
  val privateKey: ByteArray,
  val publicKey: ByteArray
)

object Ap2Crypto {
  private const val HMAC_SHA512 = "HmacSHA512"
  private const val KEY_SIZE_32 = 32

  fun generateEd25519PrivateKey(random: SecureRandom = SecureRandom()): ByteArray {
    return Ed25519PrivateKeyParameters(random).encoded
  }

  fun ed25519PublicKey(privateKey: ByteArray): ByteArray {
    return Ed25519PrivateKeyParameters(privateKey, 0).generatePublicKey().encoded
  }

  fun ed25519Sign(privateKey: ByteArray, message: ByteArray): ByteArray {
    val signer = Ed25519Signer()
    signer.init(true, Ed25519PrivateKeyParameters(privateKey, 0))
    signer.update(message, 0, message.size)
    return signer.generateSignature()
  }

  fun ed25519Verify(publicKey: ByteArray, message: ByteArray, signature: ByteArray): Boolean {
    return try {
      val verifier = Ed25519Signer()
      verifier.init(false, Ed25519PublicKeyParameters(publicKey, 0))
      verifier.update(message, 0, message.size)
      verifier.verifySignature(signature)
    } catch (_: Throwable) {
      false
    }
  }

  fun generateX25519KeyPair(random: SecureRandom = SecureRandom()): X25519KeyPair {
    val privateKey = X25519PrivateKeyParameters(random).encoded
    val publicKey = X25519PrivateKeyParameters(privateKey, 0).generatePublicKey().encoded
    return X25519KeyPair(privateKey = privateKey, publicKey = publicKey)
  }

  fun x25519SharedSecret(privateKey: ByteArray, peerPublicKey: ByteArray): ByteArray {
    val agreement = X25519Agreement()
    agreement.init(X25519PrivateKeyParameters(privateKey, 0))
    val sharedSecret = ByteArray(KEY_SIZE_32)
    agreement.calculateAgreement(X25519PublicKeyParameters(peerPublicKey, 0), sharedSecret, 0)
    return sharedSecret
  }

  fun hkdfSha512(ikm: ByteArray, salt: ByteArray, info: ByteArray, outputLength: Int): ByteArray {
    val prk = hmacSha512(salt, ikm)
    val output = ByteArrayOutputStream()
    var previous = ByteArray(0)
    var counter = 1
    while (output.size() < outputLength) {
      val input = previous + info + byteArrayOf(counter.toByte())
      previous = hmacSha512(prk, input)
      output.write(previous)
      counter += 1
    }
    return output.toByteArray().copyOf(outputLength)
  }

  fun chacha20Poly1305Encrypt(key: ByteArray, nonce: ByteArray, plainText: ByteArray): ByteArray {
    val normalizedNonce = normalizeNonce(nonce)
    val cipher = ChaCha20Poly1305()
    val params = AEADParameters(KeyParameter(key), 128, normalizedNonce, null)
    cipher.init(true, params)

    val output = ByteArray(cipher.getOutputSize(plainText.size))
    var processed = cipher.processBytes(plainText, 0, plainText.size, output, 0)
    processed += cipher.doFinal(output, processed)
    return output.copyOf(processed)
  }

  fun chacha20Poly1305Decrypt(key: ByteArray, nonce: ByteArray, cipherTextWithTag: ByteArray): ByteArray? {
    val normalizedNonce = normalizeNonce(nonce)
    val cipher = ChaCha20Poly1305()
    val params = AEADParameters(KeyParameter(key), 128, normalizedNonce, null)
    cipher.init(false, params)

    return try {
      val output = ByteArray(cipher.getOutputSize(cipherTextWithTag.size))
      var processed = cipher.processBytes(cipherTextWithTag, 0, cipherTextWithTag.size, output, 0)
      processed += cipher.doFinal(output, processed)
      output.copyOf(processed)
    } catch (_: InvalidCipherTextException) {
      null
    } catch (_: Throwable) {
      null
    }
  }

  private fun hmacSha512(key: ByteArray, message: ByteArray): ByteArray {
    val mac = Mac.getInstance(HMAC_SHA512)
    mac.init(SecretKeySpec(key, HMAC_SHA512))
    mac.update(message)
    return mac.doFinal()
  }

  private fun normalizeNonce(nonce: ByteArray): ByteArray {
    return when (nonce.size) {
      12 -> nonce
      8 -> ByteArray(12).apply {
        System.arraycopy(nonce, 0, this, 4, nonce.size)
      }

      else -> throw IllegalArgumentException("ChaCha20-Poly1305 nonce must be 8 or 12 bytes")
    }
  }
}
