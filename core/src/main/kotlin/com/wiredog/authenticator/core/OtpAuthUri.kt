package com.wiredog.authenticator.core

import java.io.ByteArrayOutputStream

/** A link split into its parts. Lenient, because websites write these loosely. */
internal class Link(val scheme: String, val host: String, val path: String, val query: List<Pair<String, String>>) {
    companion object {
        fun parse(text: String): Link? {
            val colon = text.indexOf("://")
            if (colon <= 0) return null
            val scheme = text.substring(0, colon)
            if (!scheme.all { it.isLetterOrDigit() || it in "+-." }) return null
            var rest = text.substring(colon + 3).substringBefore('#')
            val query = if ('?' in rest) rest.substringAfter('?') else ""
            rest = rest.substringBefore('?')
            val host = rest.substringBefore('/')
            val path = rest.substring(host.length)
            val items = query.split('&').filter { it.isNotEmpty() }.map {
                decode(it.substringBefore('=')) to decode(if ('=' in it) it.substringAfter('=') else "")
            }
            return Link(scheme, host, decode(path), items)
        }

        /** Percent escapes only. A plus sign stays a plus sign. */
        fun decode(text: String): String {
            if ('%' !in text) return text
            val bytes = text.toByteArray(Charsets.UTF_8)
            val out = ByteArrayOutputStream(bytes.size)
            var i = 0
            while (i < bytes.size) {
                if (bytes[i] == '%'.code.toByte() && i + 2 < bytes.size) {
                    val hex = String(bytes, i + 1, 2, Charsets.US_ASCII).toIntOrNull(16)
                    if (hex != null && hex >= 0) {
                        out.write(hex)
                        i += 3
                        continue
                    }
                }
                out.write(bytes[i].toInt())
                i++
            }
            return out.toString("UTF-8")
        }

        fun encode(text: String, allowed: String): String = buildString {
            for (byte in text.toByteArray(Charsets.UTF_8)) {
                val c = (byte.toInt() and 0xFF).toChar()
                if (c in 'a'..'z' || c in 'A'..'Z' || c in '0'..'9' || c in "-._~" || c in allowed) append(c)
                else append('%').append("%02X".format(byte.toInt() and 0xFF))
            }
        }
    }
}

/** `otpauth://` links, the form a website's QR code and most apps' exports use. */
object OtpAuthUri {
    enum class Problem { NOT_A_CODE, BAD_KEY, UNSUPPORTED }

    class Failure(val problem: Problem) : Exception("Not a usable code")

    const val MAX_LENGTH = 4096

    fun parse(text: String, now: Long = System.currentTimeMillis()): Entry {
        val trimmed = text.trim()
        val link = if (trimmed.length <= MAX_LENGTH) Link.parse(trimmed) else null
        if (link == null || link.scheme.lowercase() != "otpauth") throw Failure(Problem.NOT_A_CODE)
        val kind = OtpKind.from(link.host.lowercase()) ?: throw Failure(Problem.UNSUPPORTED)
        val query = HashMap<String, String>()
        link.query.forEach { (name, value) -> query[name.lowercase()] = value }

        val secret = (Base32.decode(query["secret"] ?: "") as? Base32.Result.Ok)?.data
            ?: throw Failure(Problem.BAD_KEY)

        val label = link.path.removePrefix("/")
        var issuer = ""
        var account = label
        val colon = label.indexOf(':')
        if (colon >= 0) {
            issuer = label.substring(0, colon)
            account = label.substring(colon + 1)
        }
        query["issuer"]?.takeIf { it.isNotEmpty() }?.let { issuer = it }

        var algorithm = OtpAlgorithm.SHA1
        query["algorithm"]?.takeIf { it.isNotEmpty() }?.let {
            algorithm = OtpAlgorithm.from(it.uppercase().replace("-", "")) ?: throw Failure(Problem.UNSUPPORTED)
        }
        val digits = query["digits"]?.toIntOrNull() ?: 6
        val period = query["period"]?.toIntOrNull() ?: 30
        if (digits !in Otp.DIGITS || period !in Otp.PERIODS) throw Failure(Problem.UNSUPPORTED)

        val counter = query["counter"]?.toULongOrNull() ?: 0u
        // The largest counter has no next code.
        if (kind == OtpKind.HOTP && counter == ULong.MAX_VALUE) throw Failure(Problem.UNSUPPORTED)

        return Entry(
            issuer = clip(issuer), account = clip(account), secret = Secret(secret), kind = kind.value,
            algorithm = algorithm.value, digits = digits, period = period, counter = counter, modified = now,
        )
    }

    /** Names are limited so a hostile file can't make enormous ones. */
    internal fun clip(text: String): String = text.trim().take(200)

    fun string(entry: Entry): String {
        val label = if (entry.issuer.isEmpty()) entry.account else "${entry.issuer}:${entry.account}"
        val items = mutableListOf("secret" to Base32.encode(entry.secret.bytes))
        if (entry.issuer.isNotEmpty()) items += "issuer" to entry.issuer
        items += "algorithm" to entry.algorithm
        items += "digits" to entry.digits.toString()
        if (entry.kind == OtpKind.HOTP.value) items += "counter" to entry.counter.toString()
        else items += "period" to entry.period.toString()
        val query = items.joinToString("&") { (name, value) -> "$name=" + Link.encode(value, "!$'()*,;:@/?") }
        return "otpauth://${entry.kind}/${Link.encode(label, "!$&'()*+,;=:@/")}?$query"
    }
}
