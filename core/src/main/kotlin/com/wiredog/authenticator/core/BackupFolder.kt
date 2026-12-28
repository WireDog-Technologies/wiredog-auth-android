package com.wiredog.authenticator.core

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** The few things a backup needs from a folder, so it works on any storage. */
interface BackupDirectory {
    fun names(): List<String>
    fun read(name: String): ByteArray
    /** Replaces the file without ever leaving a damaged copy in its place. */
    fun write(name: String, data: ByteArray)
    fun delete(name: String)
    fun lastModified(name: String): Long?
}

/**
 * Automatic backups in a folder the user picked: one file a day, the last 5 kept, each one reopened after writing.
 *
 * File names carry the install ID, so two devices sharing one folder never replace or rotate out each other's files.
 */
class BackupFolder(private val directory: BackupDirectory, install: String) {
    private val tag = install.take(8)

    sealed interface Outcome {
        data class Written(val name: String) : Outcome
        /** An empty list never replaces a backup that has codes in it. `newest` is when that one was written. */
        data class SkippedEmpty(val newest: Long) : Outcome
    }

    fun fileName(millis: Long): String {
        val day = DateTimeFormatter.ofPattern("yyyy-MM-dd", Locale.US)
            .format(Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()))
        return "$PREFIX$day $tag.${BackupFile.EXTENSION}"
    }

    /** This install's files, oldest first. */
    fun ownFiles(): List<String> {
        val suffix = " $tag.${BackupFile.EXTENSION}"
        return directory.names().filter { it.startsWith(PREFIX) && it.endsWith(suffix) }.sorted()
    }

    fun write(records: List<Entry>, key: BackupFile.Key, now: Long = System.currentTimeMillis()): Outcome {
        if (records.none { it.isLive }) {
            ownFiles().lastOrNull()?.let { return Outcome.SkippedEmpty(directory.lastModified(it) ?: now) }
        }
        val name = fileName(now)
        directory.write(name, BackupFile.write(records, key, now))
        if (BackupFile.read(directory.read(name), key).size != records.size) throw BackupError(BackupProblem.DAMAGED)
        ownFiles().dropLast(KEEP).forEach { runCatching { directory.delete(it) } }
        return Outcome.Written(name)
    }

    companion object {
        const val KEEP = 5
        private const val PREFIX = "WireDog Auth backup "
    }
}
