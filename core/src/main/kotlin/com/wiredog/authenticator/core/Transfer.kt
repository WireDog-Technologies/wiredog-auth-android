package com.wiredog.authenticator.core

import java.io.ByteArrayOutputStream
import java.util.Base64
import java.util.zip.Deflater
import java.util.zip.Inflater

/**
 * Moving codes between devices with QR codes only. See `docs/file-format.md`.
 *
 * The new device shows a one-time 256-bit secret. The old device encrypts its list with a key made from it and shows
 * the result as a repeating series of QR codes.
 */
object Transfer {
    private const val OFFER_PREFIX = "wdauth-move:1:"
    private const val PART_PREFIX = "wdauth-part:1:"
    const val CHUNK_SIZE = 420
    private const val MAX_PARTS = 200
    private const val MAX_PLAIN_BYTES = 5_000_000

    class Offer private constructor(private val secret: ByteArray) {
        constructor() : this(Crypto.randomBytes(32))

        val text: String get() = OFFER_PREFIX + Base64.getEncoder().encodeToString(secret)

        internal val key: ByteArray get() = Crypto.hkdfSha256(secret, "wiredog-authenticator-move-1")

        companion object {
            fun parse(text: String): Offer? {
                if (!text.startsWith(OFFER_PREFIX)) return null
                val secret = decode(text.removePrefix(OFFER_PREFIX)) ?: return null
                return if (secret.size == 32) Offer(secret) else null
            }
        }
    }

    private fun decode(text: String): ByteArray? = try {
        Base64.getDecoder().decode(text)
    } catch (_: IllegalArgumentException) {
        null
    }

    /** The texts of the QR codes, in order. Only codes in the list are sent. */
    fun parts(records: List<Entry>, offer: Offer): List<String> {
        val live = records.filter { it.isLive }
        val sealed = Crypto.seal(deflate(canonicalJson(recordsToJson(live))), offer.key, "$PART_PREFIX${live.size}")
        val total = maxOf(1, (sealed.size + CHUNK_SIZE - 1) / CHUNK_SIZE)
        if (total > MAX_PARTS) throw CryptoFailure()
        return (0 until total).map { i ->
            val chunk = sealed.copyOfRange(i * CHUNK_SIZE, minOf(sealed.size, (i + 1) * CHUNK_SIZE))
            "$PART_PREFIX${live.size}:$i:$total:${Base64.getEncoder().encodeToString(chunk)}"
        }
    }

    /** Collects parts in any order, on the new device. */
    class Receiver(val offer: Offer) {
        private val chunks = HashMap<Int, ByteArray>()
        var total = 0
            private set
        var codeCount = 0
            private set

        val received: Int get() = chunks.size
        val isComplete: Boolean get() = total > 0 && chunks.size == total
        val codesSoFar: Int get() = if (total == 0) 0 else codeCount * chunks.size / total

        /** Returns false for anything that isn't a part of this move. */
        fun accept(text: String): Boolean {
            if (text.length >= 2000 || !text.startsWith(PART_PREFIX)) return false
            val fields = text.removePrefix(PART_PREFIX).split(':')
            if (fields.size != 4) return false
            val count = fields[0].toIntOrNull() ?: return false
            val index = fields[1].toIntOrNull() ?: return false
            val parts = fields[2].toIntOrNull() ?: return false
            val chunk = decode(fields[3]) ?: return false
            if (count !in 0..10_000 || parts !in 1..MAX_PARTS || index !in 0 until parts) return false
            if (parts != total || count != codeCount) {
                chunks.clear()
                total = parts
                codeCount = count
            }
            chunks[index] = chunk
            return true
        }

        fun records(): List<Entry> {
            if (!isComplete) throw CryptoFailure()
            val sealed = ByteArrayOutputStream()
            for (i in 0 until total) sealed.write(chunks.getValue(i))
            val packed = Crypto.open(sealed.toByteArray(), offer.key, "$PART_PREFIX$codeCount")
            return recordsFromJson(inflate(packed))
        }
    }

    /** Raw DEFLATE (RFC 1951). */
    internal fun deflate(data: ByteArray): ByteArray {
        val deflater = Deflater(Deflater.DEFAULT_COMPRESSION, true)
        deflater.setInput(data)
        deflater.finish()
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(65_536)
        while (!deflater.finished()) out.write(buffer, 0, deflater.deflate(buffer))
        deflater.end()
        return out.toByteArray()
    }

    /** Raw DEFLATE with a size limit. */
    internal fun inflate(data: ByteArray): ByteArray {
        val inflater = Inflater(true)
        // The extra byte is what this API asks for with raw data.
        inflater.setInput(data + 0)
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(65_536)
        try {
            while (!inflater.finished()) {
                val count = inflater.inflate(buffer)
                if (count == 0 && !inflater.finished()) throw CryptoFailure()
                out.write(buffer, 0, count)
                if (out.size() > MAX_PLAIN_BYTES) throw CryptoFailure()
            }
        } catch (_: java.util.zip.DataFormatException) {
            throw CryptoFailure()
        } finally {
            inflater.end()
        }
        return out.toByteArray()
    }
}
