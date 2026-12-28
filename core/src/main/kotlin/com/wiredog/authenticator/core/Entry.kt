package com.wiredog.authenticator.core

import java.util.Base64
import java.util.UUID
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** Raw key bytes, compared by content. Never printed. */
class Secret(private val data: ByteArray) {
    val bytes: ByteArray get() = data.copyOf()
    val size: Int get() = data.size
    fun isEmpty() = data.isEmpty()
    val base64: String get() = Base64.getEncoder().encodeToString(data)

    override fun equals(other: Any?) = other is Secret && data.contentEquals(other.data)
    override fun hashCode() = data.contentHashCode()
    override fun toString() = "Secret"

    companion object {
        val EMPTY = Secret(ByteArray(0))
    }
}

fun newId(): String = UUID.randomUUID().toString().uppercase()

/** The ID in the form files use, or null if it isn't a UUID. */
fun parseId(text: String): String? =
    if (UUID_PATTERN.matches(text)) text.uppercase() else null

private val UUID_PATTERN = Regex("[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}")

class BadRecord : Exception("A record can't be read")

/**
 * One code, or the record that one was deleted for good.
 *
 * `kind` and `algorithm` are kept as text so that a value from a newer version survives a round trip.
 */
data class Entry(
    val id: String = newId(),
    val revision: Long = 1,
    /** Milliseconds since 1970. */
    val modified: Long = System.currentTimeMillis(),
    /** The install that made the last change. */
    val origin: String = newId(),
    val created: Long = modified,
    val issuer: String = "",
    val account: String = "",
    val note: String = "",
    /** The sites AutoFill suggests this code for. Empty means work it out from the site's name. */
    val websites: List<String> = emptyList(),
    val secret: Secret,
    val kind: String = OtpKind.TOTP.value,
    val algorithm: String = OtpAlgorithm.SHA1.value,
    val digits: Int = 6,
    val period: Int = 30,
    /** Unsigned, as counters are. */
    val counter: ULong = 0u,
    val pinned: Boolean = false,
    /** Place in the user's own order. Its own value, not a row number. */
    val position: Double = 0.0,
    /** When it went to Trash, in milliseconds. Null means it is in the list. */
    val trashed: Long? = null,
    /** Deleted for good. Only the ID and change fields remain. */
    val purged: Boolean = false,
    /** Fields written by a newer version. */
    val extra: Map<String, JsonElement> = emptyMap(),
) {
    val otpKind: OtpKind? get() = OtpKind.from(kind)
    val otpAlgorithm: OtpAlgorithm? get() = OtpAlgorithm.from(algorithm)
    val isLive: Boolean get() = !purged && trashed == null

    /** What the list calls it when a site gave no name. */
    val title: String get() = issuer.ifEmpty { account }
    val subtitle: String get() = if (issuer.isEmpty()) "" else account

    /** False for a kind, method or size this version can't compute. */
    val isUsable: Boolean
        get() = otpKind != null && otpAlgorithm != null && !secret.isEmpty() &&
            digits in Otp.DIGITS && period in Otp.PERIODS

    fun code(atMillis: Long): String? {
        if (!isUsable) return null
        val step = if (otpKind == OtpKind.TOTP) Otp.totpCounter(atMillis, period) else counter
        return Otp.hotp(secret.bytes, step, digits, otpAlgorithm!!)
    }

    /** The code after this one. Counter codes have no "next" to show. */
    fun nextCode(atMillis: Long): String? =
        if (otpKind == OtpKind.TOTP && isUsable) code(atMillis + period * 1000L) else null

    /** Two entries with this in common make the same codes. */
    val codeIdentity: String get() = "$kind|$algorithm|$digits|$period|${secret.base64}"

    /** Marks a change made on this install. */
    fun touched(by: String, now: Long = System.currentTimeMillis()): Entry = copy(
        // A restored file can hold any number, and going past the largest would wrap around.
        revision = if (revision < Long.MAX_VALUE) revision + 1 else revision,
        modified = now,
        origin = by,
    )

    /** The next code of a counter code. Stops at the largest counter. */
    fun advanced(): Entry = if (counter < ULong.MAX_VALUE) copy(counter = counter + 1u) else this

    /** Removes everything but the record that it existed. */
    fun purged(by: String, now: Long = System.currentTimeMillis()): Entry = touched(by, now).copy(
        purged = true, issuer = "", account = "", note = "", websites = emptyList(), secret = Secret.EMPTY,
        counter = 0u, pinned = false, extra = emptyMap(),
    )

    fun toJson(): JsonObject {
        val map = LinkedHashMap<String, JsonElement>()
        extra.forEach { (key, value) -> if (key !in KNOWN) map[key] = value }
        map["id"] = JsonPrimitive(id)
        map["revision"] = JsonPrimitive(revision)
        map["modified"] = JsonPrimitive(modified)
        map["origin"] = JsonPrimitive(origin)
        map["created"] = JsonPrimitive(created)
        map["issuer"] = JsonPrimitive(issuer)
        map["account"] = JsonPrimitive(account)
        map["note"] = JsonPrimitive(note)
        if (websites.isNotEmpty()) map["websites"] = JsonArray(websites.map { JsonPrimitive(it) })
        map["secret"] = JsonPrimitive(secret.base64)
        map["kind"] = JsonPrimitive(kind)
        map["algorithm"] = JsonPrimitive(algorithm)
        map["digits"] = JsonPrimitive(digits)
        map["period"] = JsonPrimitive(period)
        map["counter"] = JsonPrimitive(counter.toString().toBigInteger())
        map["pinned"] = JsonPrimitive(pinned)
        // Whole numbers are written without a decimal point, as on the other platforms.
        map["position"] =
            if (position % 1.0 == 0.0 && position in -1e15..1e15) JsonPrimitive(position.toLong())
            else JsonPrimitive(position)
        trashed?.let { map["trashed"] = JsonPrimitive(it) }
        map["purged"] = JsonPrimitive(purged)
        return JsonObject(map)
    }

    companion object {
        private val KNOWN = setOf(
            "id", "revision", "modified", "origin", "created", "issuer", "account", "note", "secret", "kind",
            "algorithm", "digits", "period", "counter", "pinned", "position", "trashed", "purged", "website",
            "websites",
        )

        /** Throws [BadRecord] when a field is missing or has the wrong type. */
        fun fromJson(element: JsonElement): Entry {
            val box = element.obj ?: throw BadRecord()
            fun <T> read(key: String, fallback: T, convert: (JsonElement) -> T?): T {
                val value = box[key]
                if (value == null || value is JsonNull) return fallback
                return convert(value) ?: throw BadRecord()
            }
            fun <T : Any> required(key: String, convert: (JsonElement) -> T?): T =
                box[key]?.let(convert) ?: throw BadRecord()

            // `website` held one address before `websites`. It is still read, and never written.
            val single = read("website", "") { it.str }
            return Entry(
                id = required("id") { e -> e.str?.let(::parseId) },
                revision = required("revision") { it.long },
                modified = required("modified") { it.long },
                origin = required("origin") { e -> e.str?.let(::parseId) },
                created = read("created", 0L) { it.long },
                issuer = read("issuer", "") { it.str },
                account = read("account", "") { it.str },
                note = read("note", "") { it.str },
                websites = read("websites", if (single.isEmpty()) emptyList() else listOf(single)) { e ->
                    e.arr?.map { it.str ?: throw BadRecord() }
                },
                secret = read("secret", Secret.EMPTY) { e ->
                    e.str?.let { text ->
                        try {
                            Secret(Base64.getDecoder().decode(text))
                        } catch (_: IllegalArgumentException) {
                            null
                        }
                    }
                },
                kind = read("kind", "totp") { it.str },
                algorithm = read("algorithm", "SHA1") { it.str },
                digits = read("digits", 6) { it.int },
                period = read("period", 30) { it.int },
                counter = read("counter", 0UL) { e -> (e as? JsonPrimitive)?.takeIf { !it.isString }?.content?.toULongOrNull() },
                pinned = read("pinned", false) { it.bool },
                position = read("position", 0.0) { e ->
                    (e as? JsonPrimitive)?.takeIf { !it.isString }?.content?.toDoubleOrNull()
                },
                trashed = read<Long?>("trashed", null) { it.long },
                purged = read("purged", false) { it.bool },
                extra = box.filterKeys { it !in KNOWN },
            )
        }
    }
}

internal fun recordsToJson(records: List<Entry>): JsonObject =
    JsonObject(mapOf("records" to JsonArray(records.map { it.toJson() })))

internal fun recordsFromJson(data: ByteArray): List<Entry> =
    parseJson(data).obj?.get("records").arr?.map { Entry.fromJson(it) } ?: throw BadRecord()
