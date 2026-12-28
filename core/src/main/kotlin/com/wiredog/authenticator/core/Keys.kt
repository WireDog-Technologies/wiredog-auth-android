package com.wiredog.authenticator.core

/** The key storage can't be read right now. Try again later. */
class KeyStoreUnavailable : Exception("Key storage is not ready")

/** Everything the app keeps in key storage. Erasing the device removes them all, so a new item must be added here. */
object KeyName {
    const val VAULT_WRAPPING = "vault-wrapping-key"
    const val BACKUP = "backup-key"
    const val INSTALL = "install-id"
    val all = listOf(VAULT_WRAPPING, BACKUP, INSTALL)
}

/** Where the few device secrets live. */
interface KeyStore {
    fun read(name: String): ByteArray?
    fun write(name: String, data: ByteArray)
    /** Succeeds when there is nothing to delete. */
    fun delete(name: String)
}

/** For tests and demo mode. */
open class MemoryKeyStore : KeyStore {
    val items = HashMap<String, ByteArray>()
    override fun read(name: String): ByteArray? = items[name]
    override fun write(name: String, data: ByteArray) {
        items[name] = data
    }

    override fun delete(name: String) {
        items.remove(name)
    }
}

/** A random ID for this install, so two devices never claim to be the same one. */
fun installId(keys: KeyStore): String {
    val stored = runCatching { keys.read(KeyName.INSTALL) }.getOrNull()?.let { parseId(String(it, Charsets.UTF_8)) }
    if (stored != null) return stored
    val id = newId()
    runCatching { keys.write(KeyName.INSTALL, id.toByteArray(Charsets.UTF_8)) }
    return id
}
