package com.wiredog.authenticator.app

import android.content.Context
import android.content.SharedPreferences
import android.view.autofill.AutofillManager
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.wiredog.authenticator.core.Entry
import com.wiredog.authenticator.core.KeyStore
import com.wiredog.authenticator.core.Merge
import com.wiredog.authenticator.core.OtpKind
import com.wiredog.authenticator.core.ReviewGate
import com.wiredog.authenticator.core.TextSlot
import com.wiredog.authenticator.core.VaultError
import com.wiredog.authenticator.core.VaultProblem
import com.wiredog.authenticator.core.VaultStore
import com.wiredog.authenticator.core.installId
import com.wiredog.authenticator.services.AndroidKeyStore
import com.wiredog.authenticator.services.BackupService
import com.wiredog.authenticator.services.BackupStatus
import com.wiredog.authenticator.services.Clipboard
import com.wiredog.authenticator.services.SettingsKey
import com.wiredog.authenticator.services.settings
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Where the list lives. Excluded from every kind of Android backup. */
fun vaultDirectory(context: Context): File = context.noBackupFilesDir

fun exportDirectory(context: Context): File = File(context.cacheDir, "export")

/** Screens read this, and only the store below it. */
class AppModel(
    private val context: Context,
    private val store: VaultStore,
    private val keys: KeyStore,
    private val prefs: SharedPreferences,
    private val scope: CoroutineScope,
    /** Demo mode never touches the system. */
    val isDemo: Boolean = false,
) {
    private var install = installId(keys)
    val backup = BackupService(context, keys, install, scope, prefs)

    /** Set by the screen that is showing, to make a copy felt and spoken. */
    var onCopied: () -> Unit = {}

    var records by mutableStateOf(emptyList<Entry>())
        private set

    /** Set when the list can't be opened. The app then shows the problem screen and never an empty list. */
    var problem by mutableStateOf<VaultProblem?>(null)
        private set

    private val saveFailedState = mutableStateOf(false)
    var saveFailed: Boolean
        get() = saveFailedState.value
        set(value) {
            saveFailedState.value = value
            if (value) reviewGate.noteProblem()
        }

    private val reviewGate = ReviewGate(object : TextSlot {
        override fun load() = prefs.getString("reviewState", null)
        override fun save(text: String?) = prefs.edit().putString("reviewState", text).apply()
    })

    /** A code was just added, so the next return to the list is a good moment to ask for a rating. */
    private var justAdded = false

    /** From the moment the person confirms until everything is gone. Nothing is read or saved meanwhile. */
    var erasing by mutableStateOf(prefs.getBoolean(SettingsKey.ERASING, false))
        private set
    var eraseFailed by mutableStateOf(false)
        private set
    private var eraseRunning = false

    private val onboardedState = mutableStateOf(prefs.getBoolean(SettingsKey.ONBOARDED, false))
    var onboarded: Boolean
        get() = onboardedState.value
        set(value) {
            onboardedState.value = value
            prefs.edit().putBoolean(SettingsKey.ONBOARDED, value).apply()
        }

    private val appLockState = mutableStateOf(prefs.getBoolean(SettingsKey.APP_LOCK, false))
    var appLock: Boolean
        get() = appLockState.value
        set(value) {
            appLockState.value = value
            prefs.edit().putBoolean(SettingsKey.APP_LOCK, value).apply()
        }

    private val lockDelayState = mutableStateOf(prefs.getInt(SettingsKey.LOCK_DELAY, 60))
    /** Seconds after leaving the app. */
    var lockDelay: Int
        get() = lockDelayState.value
        set(value) {
            lockDelayState.value = value
            prefs.edit().putInt(SettingsKey.LOCK_DELAY, value).apply()
        }

    private val hideCodesState = mutableStateOf(prefs.getBoolean(SettingsKey.HIDE_CODES, false))
    var hideCodes: Boolean
        get() = hideCodesState.value
        set(value) {
            hideCodesState.value = value
            prefs.edit().putBoolean(SettingsKey.HIDE_CODES, value).apply()
            revealed = emptySet()
        }

    private val hideInSwitcherState = mutableStateOf(prefs.getBoolean(SettingsKey.HIDE_IN_SWITCHER, true))
    var hideInSwitcher: Boolean
        get() = hideInSwitcherState.value
        set(value) {
            hideInSwitcherState.value = value
            prefs.edit().putBoolean(SettingsKey.HIDE_IN_SWITCHER, value).apply()
        }

    private val screenshotsState = mutableStateOf(prefs.getBoolean(SettingsKey.ALLOW_SCREENSHOTS, false))
    var allowScreenshots: Boolean
        get() = screenshotsState.value
        set(value) {
            screenshotsState.value = value
            prefs.edit().putBoolean(SettingsKey.ALLOW_SCREENSHOTS, value).apply()
        }

    private val noticeState = mutableLongStateOf(prefs.getLong(SettingsKey.NOTICE_HIDDEN_UNTIL, 0))
    var noticeHiddenUntil: Long
        get() = noticeState.longValue
        set(value) {
            noticeState.longValue = value
            prefs.edit().putLong(SettingsKey.NOTICE_HIDDEN_UNTIL, value).apply()
        }

    /** Null until the system has been asked. */
    var autoFillOn by mutableStateOf<Boolean?>(null)
        private set

    /** Codes shown by a tap while "hide codes" is on. */
    var revealed by mutableStateOf(emptySet<String>())
    var copiedId by mutableStateOf<String?>(null)
        private set
    private var copyTask: Job? = null

    init {
        load()
    }

    fun load() {
        if (erasing) return
        try {
            store.load()
            problem = null
            records = store.records
            if (records.isNotEmpty()) onboarded = true
            val expired = Merge.expireTrash(records, install)
            if (expired != records) commit(expired)
        } catch (error: VaultError) {
            problem = error.problem
            records = emptyList()
        }
    }

    // Reading

    val live: List<Entry>
        get() {
            val entries = records.filter { it.isLive }
            return entries.filter { it.pinned }.sortedWith(Merge.order) + entries.filter { !it.pinned }.sortedWith(Merge.order)
        }

    val trash: List<Entry>
        get() = records.filter { !it.purged && it.trashed != null }.sortedByDescending { it.trashed ?: 0 }

    /** Any secret at all, in the list or in Trash. */
    val hasSecrets: Boolean get() = records.any { !it.purged }

    fun entry(id: String?): Entry? = records.firstOrNull { it.id == id && it.isLive }

    fun search(text: String): List<Entry> {
        val needle = text.trim()
        if (needle.isEmpty()) return live
        return live.filter { it.issuer.contains(needle, true) || it.account.contains(needle, true) }
    }

    /** An entry in the list that already makes the same codes. */
    fun duplicate(of: Entry): Entry? = live.firstOrNull { it.codeIdentity == of.codeIdentity }

    // Changing

    private fun commit(new: List<Entry>): Boolean {
        if (erasing) return false
        try {
            store.save(new)
        } catch (_: VaultError) {
            saveFailed = true
            return false
        }
        // The first code AutoFill can use, however it arrived.
        if (records.none(::canAutoFill) && new.any(::canAutoFill)) {
            prefs.edit().putBoolean(SettingsKey.AUTOFILL_OFFER_DUE, true).apply()
        }
        records = new
        backup.schedule(new)
        return true
    }

    private fun change(id: String, edit: (Entry) -> Entry) {
        val i = records.indexOfFirst { it.id == id }
        if (i < 0) return
        commit(records.toMutableList().also { it[i] = edit(it[i]).touched(install) })
    }

    /** Adds one code from a QR code or typed key, and returns it as stored. */
    fun add(entry: Entry): Entry? {
        val added = entry.copy(origin = install, position = (records.maxOfOrNull { it.position } ?: 0.0) + 1)
        if (!commit(records + added)) return null
        justAdded = true
        return added
    }

    /** Restore, transfer and import. Never changes or removes a code already here. */
    fun addIncoming(incoming: List<Entry>): Merge.Addition? {
        val result = Merge.add(incoming, records, install)
        return if (commit(result.records)) result else null
    }

    fun save(edited: Entry) = change(edited.id) {
        it.copy(
            issuer = edited.issuer, account = edited.account, note = edited.note, websites = edited.websites,
            pinned = edited.pinned,
        )
    }

    fun moveToTrash(id: String) = change(id) { it.copy(trashed = System.currentTimeMillis(), pinned = false) }
    fun putBack(id: String) = change(id) { it.copy(trashed = null) }
    fun nextCounter(id: String) = change(id) { it.advanced() }

    fun deleteForGood(id: String) {
        val i = records.indexOfFirst { it.id == id }
        if (i < 0) return
        commit(records.toMutableList().also { it[i] = it[i].purged(install) })
    }

    /** The person's own order, after a drag in the list. Pinned codes stay above the rest. */
    fun reorder(source: Int, destination: Int) {
        val move = Merge.move(live, source, destination) ?: return
        change(move.id) { it.copy(position = move.position) }
    }

    // Copy and reveal

    fun copy(id: String) {
        val code = entry(id)?.code(System.currentTimeMillis()) ?: return
        Clipboard.copy(context, code)
        onCopied()
        copiedId = id
        copyTask?.cancel()
        copyTask = scope.launch {
            delay(2000)
            copiedId = null
        }
    }

    /** First tap shows a hidden code, the next one copies it. */
    fun tap(id: String) {
        if (hideCodes && id !in revealed) revealed = revealed + id else copy(id)
    }

    fun isHidden(id: String) = hideCodes && id !in revealed

    // Recovery

    /** Restoring over a list that can't be opened: the old file is kept aside, never deleted. */
    fun setAsideUnreadableList(): Boolean = try {
        store.setAsideAndReset()
        records = emptyList()
        problem = null
        true
    } catch (_: Exception) {
        saveFailed = true
        false
    }

    // Erase

    /** The person confirmed. The erasing screen takes over from here, now or at the next launch. */
    fun beginErase() {
        prefs.edit().putBoolean(SettingsKey.ERASING, true).commit()
        eraseFailed = false
        erasing = true
    }

    /**
     * Removes everything this app keeps on this device. The codes and keys go first. Runs again from the start after an
     * interruption or an error.
     */
    suspend fun finishErase() {
        if (!erasing || eraseRunning) return
        eraseRunning = true
        eraseFailed = false
        try {
            backup.stop()
            copyTask?.cancel()
            copiedId = null
            records = emptyList()
            try {
                backup.forget(install)
                store.erase()
                if (!exportDirectory(context).deleteRecursively()) throw IllegalStateException()
            } catch (_: Exception) {
                eraseFailed = true
                return
            }
            appLockState.value = false
            lockDelayState.value = 60
            hideCodesState.value = false
            hideInSwitcherState.value = true
            screenshotsState.value = false
            noticeState.longValue = 0
            saveFailedState.value = false
            problem = null
            // A new install from here on, so new backups never replace or rotate out the old files.
            install = installId(keys)
            backup.forget(install)
            reviewGate.reset()
            val editor = prefs.edit()
            prefs.all.keys.filter { it != SettingsKey.ERASING }.forEach { editor.remove(it) }
            editor.commit()
            onboardedState.value = false
            prefs.edit().remove(SettingsKey.ERASING).commit()
            erasing = false
        } finally {
            eraseRunning = false
        }
    }

    private fun canAutoFill(entry: Entry) = entry.isLive && entry.otpKind == OtpKind.TOTP

    // Rating

    /** The person can see their codes. */
    fun noteUse() {
        if (live.isNotEmpty()) reviewGate.noteUse()
    }

    /** True once after a code was added. */
    fun takeJustAdded(): Boolean = justAdded.also { justAdded = false }

    /** Whether to ask the system for its rating prompt now. Counts as asked, whether or not the system shows it. */
    fun takeReviewMoment(version: String): Boolean {
        if (isDemo || !onboarded || erasing || problem != null || live.isEmpty() ||
            backup.status == BackupStatus.Failed || !reviewGate.shouldAsk(version)
        ) return false
        reviewGate.noteAsked(version)
        return true
    }

    // AutoFill

    val autoFillSupported: Boolean
        get() = context.getSystemService(AutofillManager::class.java)?.isAutofillSupported == true

    /** Called when the app comes back, because the person may have changed the setting. */
    fun refreshAutoFill() {
        if (isDemo) {
            autoFillOn = true
            return
        }
        if (!autoFillSupported) return
        autoFillOn = runCatching {
            context.getSystemService(AutofillManager::class.java).hasEnabledAutofillServices()
        }.getOrDefault(false)
    }

    /** True once, when it is time to offer AutoFill. Never again after that. */
    fun takeAutoFillOffer(): Boolean {
        if (erasing || !autoFillSupported || !prefs.getBoolean(SettingsKey.AUTOFILL_OFFER_DUE, false) ||
            prefs.getBoolean(SettingsKey.AUTOFILL_OFFERED, false)
        ) return false
        refreshAutoFill()
        prefs.edit().putBoolean(SettingsKey.AUTOFILL_OFFERED, true).apply()
        return autoFillOn != true
    }

    fun appBecameActive() {
        if (erasing) return
        refreshAutoFill()
        if (problem == VaultProblem.NOT_READY) load()
        // While the list can't be opened, `records` is empty and says nothing about what the user has.
        if (problem != null) return
        if (backup.isBehind) backup.schedule(records)
    }

    companion object {
        fun real(app: App): AppModel {
            val keys = AndroidKeyStore(app)
            return AppModel(app, VaultStore(vaultDirectory(app), keys), keys, settings(app), app.scope)
        }
    }
}
