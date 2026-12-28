package com.wiredog.authenticator.core

import java.text.Normalizer
import java.util.Base64
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

enum class BackupProblem { DAMAGED, NEWER_VERSION, WRONG_PASSWORD }

class BackupError(val problem: BackupProblem) : Exception(problem.name)

/** The password-protected file used for backups and encrypted export. See `docs/file-format.md`. */
object BackupFile {
    private const val FORMAT = "wiredog-authenticator-backup"
    private const val VERSION = 1
    const val EXTENSION = "wdauth"
    const val MAX_BYTES = 10_000_000

    class Kdf(val name: String, val salt: ByteArray, val iterations: Int, val memoryBytes: Int) {
        companion object {
            /** Fresh settings. Memory and passes are pending test T-6. */
            fun fresh(iterations: Int = 3, memoryBytes: Int = 64 * 1024 * 1024) =
                Kdf("argon2id", Crypto.randomBytes(Crypto.SALT_LENGTH), iterations, memoryBytes)
        }

        internal fun toJson() = JsonObject(
            mapOf(
                "name" to JsonPrimitive(name),
                "salt" to JsonPrimitive(Base64.getEncoder().encodeToString(salt)),
                "iterations" to JsonPrimitive(iterations),
                "memoryBytes" to JsonPrimitive(memoryBytes),
            ),
        )
    }

    /** A key made from a password, kept so automatic backups don't need the password again. */
    class Key(val kdf: Kdf, val key: ByteArray) {
        constructor(password: String, kdf: Kdf = Kdf.fresh()) : this(
            kdf,
            Crypto.argon2id(passwordBytes(password), kdf.salt, kdf.iterations, kdf.memoryBytes),
        )

        fun serialize(): ByteArray = canonicalJson(
            JsonObject(mapOf("kdf" to kdf.toJson(), "key" to JsonPrimitive(Base64.getEncoder().encodeToString(key)))),
        )

        companion object {
            fun deserialize(data: ByteArray): Key? = runCatching {
                val json = parseJson(data).obj!!
                Key(readKdf(json["kdf"].obj!!), Base64.getDecoder().decode(json["key"].str!!))
            }.getOrNull()
        }
    }

    private class Envelope(val created: Long, val kdf: Kdf, val data: ByteArray)

    internal fun passwordBytes(password: String): ByteArray =
        Normalizer.normalize(password.trim(), Normalizer.Form.NFC).toByteArray(Charsets.UTF_8)

    private fun context(created: Long, kdf: Kdf) =
        "$FORMAT|1|$created|${kdf.name}|${Base64.getEncoder().encodeToString(kdf.salt)}|${kdf.iterations}|${kdf.memoryBytes}"

    private fun readKdf(json: JsonObject) = Kdf(
        json["name"].str!!,
        Base64.getDecoder().decode(json["salt"].str!!),
        json["iterations"].int!!,
        json["memoryBytes"].int!!,
    )

    fun write(records: List<Entry>, key: Key, now: Long = System.currentTimeMillis()): ByteArray {
        val sealed = Crypto.seal(canonicalJson(recordsToJson(records)), key.key, context(now, key.kdf))
        return canonicalJson(
            JsonObject(
                mapOf(
                    "format" to JsonPrimitive(FORMAT),
                    "version" to JsonPrimitive(VERSION),
                    "created" to JsonPrimitive(now),
                    "cipher" to JsonPrimitive("AES-256-GCM"),
                    "kdf" to key.kdf.toJson(),
                    "data" to JsonPrimitive(Base64.getEncoder().encodeToString(sealed)),
                ),
            ),
        )
    }

    /** Checks the outside of the file, without a password. Imported files are hostile until proven otherwise. */
    private fun envelope(data: ByteArray): Envelope {
        if (data.size > MAX_BYTES) throw BackupError(BackupProblem.DAMAGED)
        val json = parseJson(data).obj
        if (json?.get("format").str != FORMAT) throw BackupError(BackupProblem.DAMAGED)
        val version = json?.get("version").long ?: throw BackupError(BackupProblem.DAMAGED)
        if (version > VERSION) throw BackupError(BackupProblem.NEWER_VERSION)
        val envelope: Envelope
        val cipher: String
        try {
            cipher = json!!["cipher"].str!!
            envelope = Envelope(json["created"].long!!, readKdf(json["kdf"].obj!!), Base64.getDecoder().decode(json["data"].str!!))
        } catch (_: RuntimeException) {
            throw BackupError(BackupProblem.DAMAGED)
        }
        if (cipher != "AES-256-GCM" || envelope.kdf.name != "argon2id") throw BackupError(BackupProblem.NEWER_VERSION)
        val kdf = envelope.kdf
        if (kdf.salt.size != Crypto.SALT_LENGTH || kdf.iterations !in 1..10 || kdf.memoryBytes !in 8192..(256 * 1024 * 1024)) {
            throw BackupError(BackupProblem.DAMAGED)
        }
        return envelope
    }

    /** When the file was made. */
    fun inspect(data: ByteArray): Long = envelope(data).created

    fun read(data: ByteArray, password: String): List<Entry> {
        val envelope = envelope(data)
        if (passwordBytes(password).isEmpty()) throw BackupError(BackupProblem.WRONG_PASSWORD)
        return read(envelope, Key(password, envelope.kdf))
    }

    fun read(data: ByteArray, key: Key): List<Entry> = read(envelope(data), key)

    private fun read(envelope: Envelope, key: Key): List<Entry> {
        val plain = try {
            Crypto.open(envelope.data, key.key, context(envelope.created, envelope.kdf))
        } catch (_: CryptoFailure) {
            // GCM can't tell a wrong password from a changed file. A wrong password is far more likely.
            throw BackupError(BackupProblem.WRONG_PASSWORD)
        }
        return try {
            recordsFromJson(plain)
        } catch (_: BadRecord) {
            throw BackupError(BackupProblem.DAMAGED)
        }
    }
}
