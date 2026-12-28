package com.wiredog.authenticator.services

import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.wiredog.authenticator.core.BackupDirectory
import com.wiredog.authenticator.core.BackupError
import com.wiredog.authenticator.core.BackupFile
import com.wiredog.authenticator.core.BackupFolder
import com.wiredog.authenticator.core.BackupProblem
import com.wiredog.authenticator.core.Entry
import com.wiredog.authenticator.core.KeyName
import com.wiredog.authenticator.core.KeyStore
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Where the backup is, as far as the app can tell. "Survives" is only ever claimed for a cloud app it knows. */
enum class BackupPlace { CLOUD, ON_DEVICE, UNKNOWN }

sealed interface BackupStatus {
    data object Off : BackupStatus
    data class Safe(val at: Long) : BackupStatus
    data class OnDevice(val at: Long) : BackupStatus
    data class Unknown(val at: Long) : BackupStatus
    data object Failed : BackupStatus
}

private val CLOUD_APPS = mapOf(
    "com.google.android.apps.docs.storage" to "Google Drive",
    "com.google.android.apps.docs.storage.legacy" to "Google Drive",
    "com.microsoft.skydrive.content.StorageAccessProvider" to "OneDrive",
    "com.dropbox.product.android.dbapp.document_provider.documents" to "Dropbox",
)

fun placeOf(uri: Uri): BackupPlace {
    val authority = uri.authority.orEmpty()
    if (authority in CLOUD_APPS) return BackupPlace.CLOUD
    if (authority == "com.android.providers.downloads.documents") return BackupPlace.ON_DEVICE
    if (authority == "com.android.externalstorage.documents") {
        val id = runCatching {
            if (DocumentsContract.isTreeUri(uri)) DocumentsContract.getTreeDocumentId(uri) else DocumentsContract.getDocumentId(uri)
        }.getOrDefault("")
        // "primary" is the device's own storage. A memory card or USB drive can be taken out and kept.
        if (id.startsWith("primary:") || id.startsWith("home:")) return BackupPlace.ON_DEVICE
    }
    return BackupPlace.UNKNOWN
}

private class Child(val id: String, val name: String, val isFolder: Boolean, val modified: Long?)

private fun ContentResolver.children(tree: Uri, parent: String): List<Child> {
    val uri = DocumentsContract.buildChildDocumentsUriUsingTree(tree, parent)
    val columns = arrayOf(Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME, Document.COLUMN_MIME_TYPE, Document.COLUMN_LAST_MODIFIED)
    val cursor = query(uri, columns, null, null, null) ?: throw IOException("The folder can't be read")
    return cursor.use {
        buildList {
            while (it.moveToNext()) {
                add(Child(it.getString(0), it.getString(1) ?: "", it.getString(2) == Document.MIME_TYPE_DIR, if (it.isNull(3)) null else it.getLong(3)))
            }
        }
    }
}

private fun ContentResolver.writeAll(uri: Uri, data: ByteArray) {
    val stream = openOutputStream(uri, "wt") ?: throw IOException("The file can't be written")
    stream.use { it.write(data) }
}

fun ContentResolver.readLimited(uri: Uri, limit: Int): ByteArray {
    val stream = openInputStream(uri) ?: throw IOException("The file can't be read")
    return stream.use { input ->
        val out = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(65_536)
        while (true) {
            val count = input.read(buffer)
            if (count < 0) break
            out.write(buffer, 0, count)
            // One byte over is enough for the reader to refuse it.
            if (out.size() > limit) break
        }
        out.toByteArray()
    }
}

/** A folder the user picked, through Android's storage framework. */
private class TreeDirectory(private val resolver: ContentResolver, private val tree: Uri) : BackupDirectory {
    private val folder: String by lazy {
        val root = DocumentsContract.getTreeDocumentId(tree)
        if (displayName(resolver, tree) == BackupService.SUBFOLDER) return@lazy root
        resolver.children(tree, root).firstOrNull { it.isFolder && it.name == BackupService.SUBFOLDER }?.id
            ?: DocumentsContract.getDocumentId(
                DocumentsContract.createDocument(resolver, document(root), Document.MIME_TYPE_DIR, BackupService.SUBFOLDER)
                    ?: throw IOException("The folder can't be made"),
            )
    }

    private fun document(id: String) = DocumentsContract.buildDocumentUriUsingTree(tree, id)
    private fun files() = resolver.children(tree, folder).filter { !it.isFolder }
    private fun find(name: String) = files().firstOrNull { it.name == name }

    override fun names() = files().map { it.name }

    override fun read(name: String): ByteArray =
        resolver.readLimited(document((find(name) ?: throw IOException("Missing file")).id), BackupFile.MAX_BYTES)

    private fun create(name: String, data: ByteArray): Uri {
        val uri = DocumentsContract.createDocument(resolver, document(folder), MIME, name) ?: throw IOException("The file can't be made")
        resolver.writeAll(uri, data)
        if (!resolver.readLimited(uri, BackupFile.MAX_BYTES).contentEquals(data)) throw IOException("The file didn't save")
        return uri
    }

    /** Android has no atomic replace, so the new bytes exist in a second file until the real one is in place. */
    override fun write(name: String, data: ByteArray) {
        val existing = find(name)
        if (existing == null) {
            create(name, data)
            return
        }
        find("$name.partial")?.let { DocumentsContract.deleteDocument(resolver, document(it.id)) }
        val temporary = create("$name.partial", data)
        DocumentsContract.deleteDocument(resolver, document(existing.id))
        val renamed = runCatching { DocumentsContract.renameDocument(resolver, temporary, name) }.getOrNull()
        if (renamed == null || find(name) == null) {
            create(name, data)
            runCatching { DocumentsContract.deleteDocument(resolver, temporary) }
        }
    }

    override fun delete(name: String) {
        find(name)?.let { DocumentsContract.deleteDocument(resolver, document(it.id)) }
    }

    override fun lastModified(name: String) = find(name)?.modified

    private companion object {
        const val MIME = "application/octet-stream"
    }
}

/** The name shown for a picked folder or file. */
private fun displayName(resolver: ContentResolver, uri: Uri): String = runCatching {
    val document = if (DocumentsContract.isTreeUri(uri)) {
        DocumentsContract.buildDocumentUriUsingTree(uri, DocumentsContract.getTreeDocumentId(uri))
    } else uri
    resolver.query(document, arrayOf(Document.COLUMN_DISPLAY_NAME), null, null, null)?.use {
        if (it.moveToFirst()) it.getString(0) else null
    }
}.getOrNull() ?: "Backup folder"

/**
 * Automatic encrypted backups, into a folder or a single file. The derived key is kept in key storage; the password
 * never is.
 */
class BackupService(
    private val context: Context,
    private val keys: KeyStore,
    private var install: String,
    private val scope: CoroutineScope,
    private val prefs: SharedPreferences,
) {
    /** Demo mode: nothing is written. */
    private var sample = false
    private val resolver get() = context.contentResolver
    private val writing = Mutex()
    private var pending: List<Entry>? = null
    private var running = false

    var isOn by mutableStateOf(prefs.getBoolean(ON, false))
        private set
    var lastBackup by mutableStateOf(prefs.getLong(LAST, 0).takeIf { it > 0 })
        private set
    var failed by mutableStateOf(prefs.getBoolean(FAILED, false))
        private set
    var place by mutableStateOf(BackupPlace.entries.firstOrNull { it.name == prefs.getString(PLACE, "") } ?: BackupPlace.UNKNOWN)
        private set
    var folderName by mutableStateOf(prefs.getString(FOLDER_NAME, "") ?: "")
        private set
    /** True when the backup is one file the user chose, not a folder. */
    var isSingleFile by mutableStateOf(prefs.getBoolean(SINGLE, false))
        private set

    /** Demo mode only: shows a finished cloud backup without writing or storing anything. */
    fun showSample(at: Long) {
        sample = true
        isOn = true
        failed = false
        lastBackup = at
        place = BackupPlace.CLOUD
        folderName = "Google Drive"
    }

    val status: BackupStatus
        get() {
            if (!isOn) return BackupStatus.Off
            val at = lastBackup
            if (failed || at == null) return BackupStatus.Failed
            return when (place) {
                BackupPlace.CLOUD -> BackupStatus.Safe(at)
                BackupPlace.ON_DEVICE -> BackupStatus.OnDevice(at)
                BackupPlace.UNKNOWN -> BackupStatus.Unknown(at)
            }
        }

    /** A change that isn't in a backup yet, for example because the app was closed mid-write. */
    val isBehind: Boolean get() = isOn && prefs.getBoolean(BEHIND, false)

    val storedKey: BackupFile.Key?
        get() = runCatching { keys.read(KeyName.BACKUP)?.let { BackupFile.Key.deserialize(it) } }.getOrNull()

    val placeName: String
        get() = when (place) {
            BackupPlace.CLOUD -> prefs.getString(URI, null)?.let { CLOUD_APPS[Uri.parse(it).authority] } ?: folderName
            BackupPlace.ON_DEVICE -> "On this device"
            BackupPlace.UNKNOWN -> folderName
        }

    val placeDetail: String get() = if (isSingleFile) "One backup file" else "$SUBFOLDER folder"

    /**
     * Turns backup on for a folder or file the user just picked. Nothing changes unless the first file is written, so a
     * failed change of folder leaves the old backup working.
     */
    suspend fun setUp(key: BackupFile.Key, target: Uri, singleFile: Boolean, records: List<Entry>) {
        val old = prefs.getString(URI, null)
        val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        resolver.takePersistableUriPermission(target, flags)
        val written = try {
            perform(records, key, target, singleFile, isNew = true)
        } catch (error: Exception) {
            if (target.toString() != old) runCatching { resolver.releasePersistableUriPermission(target, flags) }
            throw error
        }
        keys.write(KeyName.BACKUP, key.serialize())
        if (old != null && old != target.toString()) runCatching { resolver.releasePersistableUriPermission(Uri.parse(old), flags) }
        place = placeOf(target)
        folderName = withContext(Dispatchers.IO) { displayName(resolver, target) }
        isSingleFile = singleFile
        isOn = true
        prefs.edit().putString(URI, target.toString()).putString(PLACE, place.name).putString(FOLDER_NAME, folderName)
            .putBoolean(SINGLE, singleFile).putBoolean(ON, true).apply()
        succeeded(written)
    }

    /** The new password is kept only once a file has been written with it. Older files keep the old one. */
    suspend fun changeKey(key: BackupFile.Key, records: List<Entry>) {
        val written = perform(records, key, target(), isSingleFile)
        keys.write(KeyName.BACKUP, key.serialize())
        succeeded(written)
    }

    /** Stops writing. The files already there are left alone. */
    fun turnOff() {
        prefs.getString(URI, null)?.let {
            runCatching {
                resolver.releasePersistableUriPermission(
                    Uri.parse(it), Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
                )
            }
        }
        isOn = false
        failed = false
        lastBackup = null
        prefs.edit().remove(ON).remove(URI).remove(LAST).remove(FAILED).remove(BEHIND).apply()
        runCatching { keys.delete(KeyName.BACKUP) }
    }

    /**
     * Before an erase: lets a backup already being written finish, then stops for good. A folder that doesn't answer
     * can't hold the erase up.
     */
    suspend fun stop() {
        pending = null
        for (i in 0 until 100) {
            if (!running && !writing.isLocked) break
            delay(100)
        }
        isOn = false
    }

    /** After an erase: nothing is remembered. Files in the backup folder are never touched. */
    fun forget(install: String) {
        this.install = install
        lastBackup = null
        failed = false
        place = BackupPlace.UNKNOWN
        folderName = ""
        isSingleFile = false
        runCatching {
            resolver.persistedUriPermissions.forEach {
                resolver.releasePersistableUriPermission(
                    it.uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
                )
            }
        }
    }

    /** Called after every change. */
    fun schedule(records: List<Entry>) {
        if (!isOn || sample) return
        prefs.edit().putBoolean(BEHIND, true).apply()
        pending = records
        if (running) return
        running = true
        scope.launch {
            try {
                while (true) {
                    val next = pending ?: break
                    pending = null
                    runCatching { write(next) }
                }
            } finally {
                running = false
            }
        }
    }

    suspend fun write(records: List<Entry>) {
        if (!isOn || sample) return
        try {
            val key = storedKey ?: throw BackupError(BackupProblem.DAMAGED)
            val written = perform(records, key, target(), isSingleFile)
            // Turned off or erased meanwhile: there is no backup to report on.
            if (!isOn) return
            succeeded(written)
        } catch (error: Exception) {
            if (!isOn) return
            markFailed(true)
            throw error
        }
    }

    private fun target(): Uri = prefs.getString(URI, null)?.let(Uri::parse) ?: throw BackupError(BackupProblem.DAMAGED)

    /** Writes off the main thread, and returns when the newest good file was made. */
    private suspend fun perform(records: List<Entry>, key: BackupFile.Key, target: Uri, singleFile: Boolean, isNew: Boolean = false): Long {
        val install = this.install
        return writing.withLock {
            withContext(Dispatchers.IO) {
                if (singleFile) {
                    writeFile(records, key, target, isNew)
                } else {
                    when (val outcome = BackupFolder(TreeDirectory(resolver, target), install).write(records, key)) {
                        is BackupFolder.Outcome.Written -> System.currentTimeMillis()
                        is BackupFolder.Outcome.SkippedEmpty -> outcome.newest
                    }
                }
            }
        }
    }

    private fun writeFile(records: List<Entry>, key: BackupFile.Key, target: Uri, isNew: Boolean): Long {
        // An empty list never replaces a backup that has codes in it. A file just made by the picker is empty.
        if (!isNew && records.none { it.isLive }) return lastBackup ?: System.currentTimeMillis()
        if (isNew && records.none { it.isLive }) {
            val existing = runCatching { resolver.readLimited(target, BackupFile.MAX_BYTES) }.getOrDefault(ByteArray(0))
            if (existing.isNotEmpty()) throw IOException("That file already holds something")
        }
        resolver.writeAll(target, BackupFile.write(records, key))
        if (BackupFile.read(resolver.readLimited(target, BackupFile.MAX_BYTES), key).size != records.size) {
            throw BackupError(BackupProblem.DAMAGED)
        }
        return System.currentTimeMillis()
    }

    private fun succeeded(at: Long) {
        lastBackup = at
        markFailed(false)
        prefs.edit().putLong(LAST, at).putBoolean(BEHIND, false).apply()
    }

    private fun markFailed(value: Boolean) {
        failed = value
        prefs.edit().putBoolean(FAILED, value).apply()
    }

    companion object {
        const val SUBFOLDER = "WireDog Auth"
        private const val ON = "backupOn"
        private const val URI = "backupUri"
        const val LAST = "backupLast"
        private const val FAILED = "backupFailed"
        private const val BEHIND = "backupBehind"
        private const val PLACE = "backupPlace"
        private const val FOLDER_NAME = "backupFolderName"
        private const val SINGLE = "backupSingleFile"
    }
}
