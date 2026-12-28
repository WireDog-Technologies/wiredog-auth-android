package com.wiredog.authenticator.core

/** RFC 4648 Base32, the form setup keys come in. */
object Base32 {
    private const val ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567"

    sealed interface Result {
        class Ok(val data: ByteArray) : Result
        data object Empty : Result
        /** A character that is never in a setup key. `group` counts groups of four from 1. */
        data class BadCharacter(val character: Char, val group: Int) : Result
        data object TooShort : Result
    }

    /** Spaces, hyphens, padding and letter case are ignored. */
    fun clean(text: String): String =
        text.uppercase().filterNot { it.isWhitespace() || it == '-' || it == '=' }

    fun decode(text: String): Result {
        val cleaned = clean(text)
        if (cleaned.isEmpty()) return Result.Empty
        var bits = 0
        var value = 0
        val out = java.io.ByteArrayOutputStream()
        cleaned.forEachIndexed { index, character ->
            val digit = ALPHABET.indexOf(character)
            if (digit < 0) return Result.BadCharacter(character, index / 4 + 1)
            value = ((value shl 5) or digit) and 0xFFFF
            bits += 5
            if (bits >= 8) {
                bits -= 8
                out.write((value shr bits) and 0xFF)
            }
        }
        return if (out.size() == 0) Result.TooShort else Result.Ok(out.toByteArray())
    }

    fun encode(data: ByteArray): String {
        var bits = 0
        var value = 0
        val out = StringBuilder()
        for (byte in data) {
            value = ((value shl 8) or (byte.toInt() and 0xFF)) and 0xFFFF
            bits += 8
            while (bits >= 5) {
                bits -= 5
                out.append(ALPHABET[(value shr bits) and 31])
            }
        }
        if (bits > 0) out.append(ALPHABET[(value shl (5 - bits)) and 31])
        return out.toString()
    }

    /** In groups of four, as websites show it. */
    fun grouped(data: ByteArray): String = encode(data).chunked(4).joinToString(" ")
}
