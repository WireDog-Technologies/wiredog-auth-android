package com.wiredog.authenticator.core

import java.util.Base64

/**
 * Google Authenticator's "Transfer accounts" QR codes: `otpauth-migration://offline?data=…`, a small Protocol
 * Buffers message. Only the fields used here are read.
 */
object GoogleMigration {
    /** `index` is which QR code this is, from 0. */
    class Batch(val items: List<Importer.Item>, val index: Int, val size: Int)

    fun parse(text: String, now: Long = System.currentTimeMillis()): Batch? {
        if (text.length > 16_000) return null
        val link = Link.parse(text.trim()) ?: return null
        if (link.scheme != "otpauth-migration") return null
        val encoded = link.query.firstOrNull { it.first == "data" }?.second?.replace(' ', '+') ?: return null
        val data = try {
            Base64.getDecoder().decode(encoded)
        } catch (_: IllegalArgumentException) {
            return null
        }
        val fields = fields(data) ?: return null
        val items = mutableListOf<Importer.Item>()
        var index = 0
        var size = 1
        for ((number, value) in fields) {
            when {
                number == 1 && value is ByteArray -> items += item(value, now)
                number == 3 && value is ULong -> size = value.toInt().coerceIn(0, 10_000)
                number == 4 && value is ULong -> index = value.toInt().coerceIn(0, 10_000)
            }
        }
        return Batch(items, index, size)
    }

    private fun item(data: ByteArray, now: Long): Importer.Item {
        var secret = ByteArray(0)
        var name = ""
        var issuer = ""
        var algorithm = 1uL
        var digits = 1uL
        var type = 2uL
        var counter = 0uL
        for ((number, value) in fields(data) ?: emptyList()) {
            when {
                number == 1 && value is ByteArray -> secret = value
                number == 2 && value is ByteArray -> name = value.toString(Charsets.UTF_8)
                number == 3 && value is ByteArray -> issuer = value.toString(Charsets.UTF_8)
                number == 4 && value is ULong -> algorithm = value
                number == 5 && value is ULong -> digits = value
                number == 6 && value is ULong -> type = value
                number == 7 && value is ULong -> counter = value
            }
        }
        var account = name
        val colon = name.indexOf(':')
        if (colon >= 0) {
            if (issuer.isEmpty()) issuer = name.substring(0, colon)
            account = name.substring(colon + 1)
        }
        val label = issuer.ifEmpty { account }
        if (secret.isEmpty()) return Importer.Item.Failed(label, Importer.Reason.BAD_KEY)
        val method = when (algorithm) {
            0uL, 1uL -> OtpAlgorithm.SHA1
            2uL -> OtpAlgorithm.SHA256
            3uL -> OtpAlgorithm.SHA512
            else -> null
        }
        if (method == null || (type == 1uL && counter == ULong.MAX_VALUE)) {
            return Importer.Item.Failed(label, Importer.Reason.UNSUPPORTED)
        }
        return Importer.Item.Code(
            Entry(
                issuer = OtpAuthUri.clip(issuer), account = OtpAuthUri.clip(account), secret = Secret(secret),
                kind = (if (type == 1uL) OtpKind.HOTP else OtpKind.TOTP).value, algorithm = method.value,
                digits = if (digits == 2uL) 8 else 6, counter = counter, modified = now,
            ),
        )
    }

    /** Each value is a ULong or a ByteArray. */
    private fun fields(bytes: ByteArray): List<Pair<Int, Any>>? {
        var i = 0
        val out = mutableListOf<Pair<Int, Any>>()

        fun varint(): ULong? {
            var result = 0uL
            var shift = 0
            while (i < bytes.size && shift < 64) {
                val byte = bytes[i].toInt() and 0xFF
                i++
                result = result or ((byte and 0x7F).toULong() shl shift)
                if (byte and 0x80 == 0) return result
                shift += 7
            }
            return null
        }

        while (i < bytes.size) {
            val tag = varint() ?: return null
            val number = (tag shr 3).coerceAtMost(1_000_000uL).toInt()
            when ((tag and 7uL).toInt()) {
                0 -> out += number to (varint() ?: return null)
                2 -> {
                    val length = varint() ?: return null
                    if (length > (bytes.size - i).toULong()) return null
                    out += number to bytes.copyOfRange(i, i + length.toInt())
                    i += length.toInt()
                }
                else -> return null
            }
        }
        return out
    }
}
