package com.wiredog.authenticator.core

import java.io.File
import java.io.FileOutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.Base64
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

enum class VaultProblem {
    /** The list is there but can't be read. Never treat this as an empty list. */
    CANNOT_OPEN,
    NEWER_VERSION,
    /** The device isn't ready. Try again. */
    NOT_READY,
    SAVE_FAILED,
}

class VaultError(val problem: VaultProblem) : Exception(problem.name)

/**
 * The list on this device.
 *
 * One random vault key encrypts each entry on its own. The device key only locks the vault key. The file is
 * written whole and atomically.
 */
class VaultStore(directory: File, private val keys: KeyStore) {
    val file = File(directory, "codes.wdvault")
    private var vaultKey: ByteArray? = null
    private var slot: ByteArray? = null
    private var otherSlots: List<JsonObject> = emptyList()
    private var opened = false

    var records: List<Entry> = emptyList()
        private set

    val fileExists: Boolean get() = file.exists()

    fun load() {
        opened = false
        records = emptyList()
        vaultKey = null
        slot = null
        otherSlots = emptyList()
        if (!fileExists) {
            opened = true
            return
        }
        val data = try {
            file.readBytes()
        } catch (_: java.io.IOException) {
            throw VaultError(VaultProblem.NOT_READY)
        }
        val json = parseJson(data).obj ?: throw VaultError(VaultProblem.CANNOT_OPEN)
        if (json["format"].str != FORMAT) throw VaultError(VaultProblem.CANNOT_OPEN)
        val version = json["version"].int ?: throw VaultError(VaultProblem.CANNOT_OPEN)
        if (version > VERSION) throw VaultError(VaultProblem.NEWER_VERSION)
        val wrapping = try {
            keys.read(KeyName.VAULT_WRAPPING)
        } catch (_: KeyStoreUnavailable) {
            throw VaultError(VaultProblem.NOT_READY)
        } catch (_: Exception) {
            throw VaultError(VaultProblem.CANNOT_OPEN)
        } ?: throw VaultError(VaultProblem.CANNOT_OPEN)
        try {
            val slots = json["keys"].arr!!.map { it.obj!! }
            val device = slots.first { it["type"].str == "device" }
            val sealedKey = decode(device["data"].str!!)
            val key = Crypto.open(sealedKey, wrapping, SLOT_CONTEXT)
            records = json["records"].arr!!.map { item ->
                val record = item.obj!!
                val id = parseId(record["id"].str!!)!!
                val plain = Crypto.open(decode(record["data"].str!!), key, recordContext(id))
                val entry = Entry.fromJson(parseJson(plain)!!)
                if (entry.id != id) throw VaultError(VaultProblem.CANNOT_OPEN)
                entry
            }
            vaultKey = key
            slot = sealedKey
            otherSlots = slots.filter { it["type"].str != "device" }
        } catch (_: Exception) {
            records = emptyList()
            throw VaultError(VaultProblem.CANNOT_OPEN)
        }
        opened = true
    }

    /** Replaces the list. Refuses unless the current file was opened, so an unreadable list is never written over. */
    fun save(new: List<Entry>) {
        if (!opened) throw VaultError(VaultProblem.SAVE_FAILED)
        try {
            val key = vaultKey ?: makeKey()
            val device = JsonObject(mapOf("type" to JsonPrimitive("device"), "data" to JsonPrimitive(encode(slot!!))))
            val json = JsonObject(
                mapOf(
                    "format" to JsonPrimitive(FORMAT),
                    "version" to JsonPrimitive(VERSION),
                    "cipher" to JsonPrimitive("AES-256-GCM"),
                    "keys" to JsonArray(listOf(device) + otherSlots),
                    "records" to JsonArray(
                        new.map { entry ->
                            val sealed = Crypto.seal(canonicalJson(entry.toJson()), key, recordContext(entry.id))
                            JsonObject(mapOf("id" to JsonPrimitive(entry.id), "data" to JsonPrimitive(encode(sealed))))
                        },
                    ),
                ),
            )
            file.parentFile?.mkdirs()
            val partial = File(file.parentFile, file.name + ".partial")
            FileOutputStream(partial).use {
                it.write(canonicalJson(json))
                it.fd.sync()
            }
            Files.move(partial.toPath(), file.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
            vaultKey = key
            records = new
        } catch (_: Exception) {
            throw VaultError(VaultProblem.SAVE_FAILED)
        }
    }

    /** Keeps the unreadable file under another name, then starts fresh. Used only when the user restores a backup. */
    fun setAsideAndReset(now: Long = System.currentTimeMillis()) {
        if (fileExists) {
            Files.move(file.toPath(), File(file.parentFile, "$ASIDE_PREFIX$now.wdvault").toPath())
        }
        records = emptyList()
        vaultKey = null
        slot = null
        otherSlots = emptyList()
        opened = true
    }

    /**
     * Removes the list, any unreadable copies kept aside, and every stored key. Safe to run again after an
     * interruption or an error.
     *
     * This only takes the codes off this device. It leaves no deletion records, so it never deletes a code elsewhere.
     */
    fun erase() {
        opened = false
        records = emptyList()
        vaultKey = null
        slot = null
        otherSlots = emptyList()
        file.parentFile?.listFiles()?.forEach {
            val name = it.name
            if (name == file.name || name == file.name + ".partial" ||
                (name.startsWith(ASIDE_PREFIX) && name.endsWith(".wdvault"))
            ) {
                if (!it.delete() && it.exists()) throw VaultError(VaultProblem.SAVE_FAILED)
            }
        }
        KeyName.all.forEach { keys.delete(it) }
        opened = true
    }

    private fun makeKey(): ByteArray {
        val wrapping = keys.read(KeyName.VAULT_WRAPPING)
            ?: Crypto.randomKey().also { keys.write(KeyName.VAULT_WRAPPING, it) }
        val key = Crypto.randomKey()
        slot = Crypto.seal(key, wrapping, SLOT_CONTEXT)
        return key
    }

    private fun encode(data: ByteArray) = Base64.getEncoder().encodeToString(data)
    private fun decode(text: String) = Base64.getDecoder().decode(text)

    private companion object {
        const val FORMAT = "wiredog-authenticator-vault"
        const val VERSION = 1
        const val ASIDE_PREFIX = "codes-unreadable-"
        const val SLOT_CONTEXT = "$FORMAT|1|key|device"
        fun recordContext(id: String) = "$FORMAT|1|record|$id"
    }
}
