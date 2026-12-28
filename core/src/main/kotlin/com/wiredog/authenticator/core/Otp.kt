package com.wiredog.authenticator.core

import java.nio.ByteBuffer
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

enum class OtpAlgorithm(val value: String, val label: String, internal val mac: String) {
    SHA1("SHA1", "SHA-1", "HmacSHA1"),
    SHA256("SHA256", "SHA-256", "HmacSHA256"),
    SHA512("SHA512", "SHA-512", "HmacSHA512");

    companion object {
        fun from(value: String) = entries.firstOrNull { it.value == value }
    }
}

enum class OtpKind(val value: String) {
    /** Time-based (RFC 6238). */
    TOTP("totp"),
    /** Counter-based (RFC 4226). */
    HOTP("hotp");

    companion object {
        fun from(value: String) = entries.firstOrNull { it.value == value }
    }
}

/** The published standards for website codes. HMAC comes from the platform. */
object Otp {
    val DIGITS = 6..8
    val PERIODS = 5..300

    fun hotp(secret: ByteArray, counter: ULong, digits: Int, algorithm: OtpAlgorithm): String {
        val mac = Mac.getInstance(algorithm.mac)
        mac.init(SecretKeySpec(secret, algorithm.mac))
        val hash = mac.doFinal(ByteBuffer.allocate(8).putLong(counter.toLong()).array())
        val offset = hash[hash.size - 1].toInt() and 0x0F
        val binary = ((hash[offset].toInt() and 0x7F) shl 24) or ((hash[offset + 1].toInt() and 0xFF) shl 16) or
            ((hash[offset + 2].toInt() and 0xFF) shl 8) or (hash[offset + 3].toInt() and 0xFF)
        var modulus = 1L
        repeat(digits) { modulus *= 10 }
        return (binary % modulus).toString().padStart(digits, '0')
    }

    fun totpCounter(atMillis: Long, period: Int): ULong = (maxOf(0L, atMillis) / 1000 / period).toULong()

    /** Whole seconds until the current code changes: `period` down to 1. */
    fun secondsLeft(atMillis: Long, period: Int): Int = period - ((maxOf(0L, atMillis) / 1000) % period).toInt()

    /** Split for reading: 3 and 3, 3 and 4, or 4 and 4. */
    fun split(code: String): String = code.take(code.length / 2) + " " + code.drop(code.length / 2)
}
