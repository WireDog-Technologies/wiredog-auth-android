package com.wiredog.authenticator.services

import android.content.Context
import android.os.UserManager
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import com.wiredog.authenticator.core.KeyStore
import com.wiredog.authenticator.core.KeyStoreUnavailable
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * The few device secrets, encrypted by a key that never leaves the Android Keystore.
 *
 * That key deliberately has no biometric or screen-lock requirement: Android destroys such keys when the lock changes,
 * which would take the user's codes with it. App lock is checked by the app instead.
 */
class AndroidKeyStore(private val context: Context) : KeyStore {
    private val prefs get() = settings(context, "keys")

    override fun read(name: String): ByteArray? {
        requireUnlocked()
        val stored = prefs.getString(name, null) ?: return null
        val data = Base64.decode(stored, Base64.NO_WRAP)
        val key = master() ?: throw IllegalStateException("The device key is gone")
        val cipher = Cipher.getInstance(TRANSFORM)
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, data, 0, 12))
        cipher.updateAAD(name.toByteArray())
        return cipher.doFinal(data, 12, data.size - 12)
    }

    override fun write(name: String, data: ByteArray) {
        requireUnlocked()
        val cipher = Cipher.getInstance(TRANSFORM)
        cipher.init(Cipher.ENCRYPT_MODE, master() ?: makeMaster())
        cipher.updateAAD(name.toByteArray())
        val sealed = cipher.iv + cipher.doFinal(data)
        // Written to disk before returning: a vault must never outlive the key that opens it.
        check(prefs.edit().putString(name, Base64.encodeToString(sealed, Base64.NO_WRAP)).commit()) { "Couldn't save a key" }
    }

    override fun delete(name: String) {
        if (prefs.contains(name)) check(prefs.edit().remove(name).commit()) { "Couldn't delete a key" }
        if (prefs.all.isEmpty()) keystore().deleteEntry(ALIAS)
    }

    private fun requireUnlocked() {
        if (context.getSystemService(UserManager::class.java)?.isUserUnlocked == false) throw KeyStoreUnavailable()
    }

    private fun keystore() = java.security.KeyStore.getInstance(PROVIDER).apply { load(null) }

    private fun master(): SecretKey? = keystore().getKey(ALIAS, null) as SecretKey?

    private fun makeMaster(): SecretKey {
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, PROVIDER)
        generator.init(
            KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build(),
        )
        return generator.generateKey()
    }

    private companion object {
        const val PROVIDER = "AndroidKeyStore"
        const val ALIAS = "wauth-keys"
        const val TRANSFORM = "AES/GCM/NoPadding"
    }
}
