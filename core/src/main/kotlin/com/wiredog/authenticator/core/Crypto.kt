package com.wiredog.authenticator.core

import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec
import org.bouncycastle.crypto.digests.SHA256Digest
import org.bouncycastle.crypto.generators.Argon2BytesGenerator
import org.bouncycastle.crypto.generators.HKDFBytesGenerator
import org.bouncycastle.crypto.params.Argon2Parameters
import org.bouncycastle.crypto.params.HKDFParameters

class CryptoFailure : Exception("Encryption failed")

/** AES-256-GCM from the platform, Argon2id and HKDF from Bouncy Castle. Nothing home-made, no public-key cryptography. */
object Crypto {
    private val random = SecureRandom()

    fun randomBytes(count: Int): ByteArray = ByteArray(count).also { random.nextBytes(it) }

    fun randomKey(): ByteArray = randomBytes(32)

    /** Nonce (12 bytes), ciphertext, tag (16 bytes). */
    fun seal(plain: ByteArray, key: ByteArray, context: String): ByteArray {
        val nonce = randomBytes(12)
        val cipher = cipher(Cipher.ENCRYPT_MODE, key, nonce, context)
        return nonce + cipher.doFinal(plain)
    }

    fun open(sealed: ByteArray, key: ByteArray, context: String): ByteArray {
        if (sealed.size < 28) throw CryptoFailure()
        val cipher = cipher(Cipher.DECRYPT_MODE, key, sealed.copyOfRange(0, 12), context)
        return try {
            cipher.doFinal(sealed, 12, sealed.size - 12)
        } catch (_: java.security.GeneralSecurityException) {
            throw CryptoFailure()
        }
    }

    private fun cipher(mode: Int, key: ByteArray, nonce: ByteArray, context: String): Cipher {
        if (key.size != 32) throw CryptoFailure()
        return Cipher.getInstance("AES/GCM/NoPadding").apply {
            init(mode, SecretKeySpec(key, "AES"), GCMParameterSpec(128, nonce))
            updateAAD(context.toByteArray(Charsets.UTF_8))
        }
    }

    const val SALT_LENGTH = 16

    /** Argon2id version 1.3 with one lane, giving a 256-bit key. */
    fun argon2id(password: ByteArray, salt: ByteArray, iterations: Int, memoryBytes: Int): ByteArray {
        // An empty password must never protect a file.
        if (salt.size != SALT_LENGTH || iterations < 1 || memoryBytes < 8192 || password.isEmpty()) throw CryptoFailure()
        val generator = Argon2BytesGenerator()
        generator.init(
            Argon2Parameters.Builder(Argon2Parameters.ARGON2_id)
                .withVersion(Argon2Parameters.ARGON2_VERSION_13)
                .withIterations(iterations)
                .withMemoryAsKB(memoryBytes / 1024)
                .withParallelism(1)
                .withSalt(salt)
                .build(),
        )
        return ByteArray(32).also { generator.generateBytes(password, it) }
    }

    fun hkdfSha256(secret: ByteArray, info: String): ByteArray {
        val generator = HKDFBytesGenerator(SHA256Digest())
        generator.init(HKDFParameters(secret, ByteArray(0), info.toByteArray(Charsets.UTF_8)))
        return ByteArray(32).also { generator.generateBytes(it, 0, it.size) }
    }
}
