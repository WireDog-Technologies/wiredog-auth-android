package com.wiredog.authenticator.core

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** The one JSON writer for files: sorted keys, so the same data always gives the same bytes. */
internal fun canonicalJson(value: JsonElement): ByteArray =
    StringBuilder().also { write(value, it) }.toString().toByteArray(Charsets.UTF_8)

private fun write(value: JsonElement, out: StringBuilder) {
    when (value) {
        is JsonNull -> out.append("null")
        is JsonPrimitive -> out.append(value.toString())
        is JsonArray -> {
            out.append('[')
            value.forEachIndexed { i, item ->
                if (i > 0) out.append(',')
                write(item, out)
            }
            out.append(']')
        }
        is JsonObject -> {
            out.append('{')
            value.keys.sorted().forEachIndexed { i, key ->
                if (i > 0) out.append(',')
                out.append(JsonPrimitive(key).toString()).append(':')
                write(value.getValue(key), out)
            }
            out.append('}')
        }
    }
}

/** Deeper nesting than this is refused before parsing, so a hostile file can't exhaust the stack. */
private const val MAX_DEPTH = 64

internal fun parseJson(data: ByteArray): JsonElement? {
    val text = data.toString(Charsets.UTF_8).removePrefix("\uFEFF")
    var depth = 0
    var quoted = false
    var escaped = false
    for (c in text) {
        if (quoted) {
            if (escaped) escaped = false else if (c == '\\') escaped = true else if (c == '"') quoted = false
        } else when (c) {
            '"' -> quoted = true
            '{', '[' -> if (++depth > MAX_DEPTH) return null
            '}', ']' -> depth--
        }
    }
    return try {
        Json.parseToJsonElement(text)
    } catch (_: IllegalArgumentException) {
        null
    }
}

internal val JsonElement?.obj: JsonObject? get() = this as? JsonObject
internal val JsonElement?.arr: JsonArray? get() = this as? JsonArray
internal val JsonElement?.str: String? get() = (this as? JsonPrimitive)?.takeIf { it.isString }?.content
internal val JsonElement?.long: Long? get() = (this as? JsonPrimitive)?.takeIf { !it.isString }?.content?.toLongOrNull()
internal val JsonElement?.int: Int? get() = long?.takeIf { it in Int.MIN_VALUE..Int.MAX_VALUE }?.toInt()
internal val JsonElement?.bool: Boolean?
    get() = (this as? JsonPrimitive)?.takeIf { !it.isString }?.content?.toBooleanStrictOrNull()
