package com.wiredog.authenticator.app

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.fragment.app.FragmentActivity
import com.wiredog.authenticator.services.DeviceAuth
import com.wiredog.authenticator.ui.screens.HelpTopic
import com.wiredog.authenticator.ui.screens.License
import com.wiredog.authenticator.ui.screens.SourceApp
import java.lang.ref.WeakReference
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** Pages inside Settings. On a tablet they open on the right. */
sealed interface Page {
    data object Backup : Page
    data object AppLock : Page
    data object LockDelay : Page
    data object Trash : Page
    data object Imports : Page
    data class ImportSteps(val source: SourceApp) : Page
    data object Export : Page
    data object ExportEncrypted : Page
    data object Help : Page
    data class Article(val topic: HelpTopic) : Page
    data object More : Page
    data object About : Page
    data object Licenses : Page
    data class LicenseText(val license: License) : Page
}

/** Full-screen tasks, reachable from more than one place. */
sealed interface Flow {
    data class Add(val typing: Boolean) : Flow
    data class Edit(val id: String) : Flow
    data class Reveal(val id: String, val qr: Boolean) : Flow
    data object BackupSetup : Flow
    data object ChangePassword : Flow
    data object MoveSend : Flow
    data object MoveReceive : Flow
    data object Restore : Flow
    data object ImportCodes : Flow
    data object Help : Flow
    data object AutoFillOffer : Flow
    data object Erase : Flow
}

class Router(private val scope: CoroutineScope) {
    var settingsOpen by mutableStateOf(false)
    var path by mutableStateOf(emptyList<Page>())
    var flow by mutableStateOf<Flow?>(null)
    var selected by mutableStateOf<String?>(null)
    var deleting by mutableStateOf<String?>(null)
    /** Just moved to Trash, so it can be undone. */
    var trashed by mutableStateOf<String?>(null)

    /** App lock is on screen. Everything under it is turned off, not just covered. */
    var locked by mutableStateOf(false)
    /** The person has unlocked for a protected task and hasn't left the app since. */
    private var unlocked = false

    private var activity = WeakReference<FragmentActivity>(null)

    fun attach(host: FragmentActivity) {
        activity = WeakReference(host)
    }

    /** The system prompt, with no lasting effect on the session. */
    suspend fun ask(reason: String): Boolean {
        val host = activity.get() ?: return false
        return DeviceAuth.ask(host, reason)
    }

    /** A fresh unlock, always asked for. */
    suspend fun unlock(reason: String): Boolean {
        val passed = ask(reason)
        if (passed) unlocked = true
        return passed
    }

    /** Before a protected task finishes: asks again only if the person left the app since unlocking. */
    suspend fun stillUnlocked(reason: String): Boolean = unlocked || unlock(reason)

    fun leftApp() {
        unlocked = false
        // A shown secret closes: the unlock was for this visit only.
        if (flow is Flow.Reveal) flow = null
    }

    /** Backup setup writes every code under a new password, so it is an export. */
    fun openBackupSetup(hasSecrets: Boolean) {
        scope.launch {
            if (hasSecrets && !unlock("Set up backup")) return@launch
            flow = Flow.BackupSetup
        }
    }

    fun openSettings() {
        path = emptyList()
        settingsOpen = true
    }

    fun closeSettings() {
        settingsOpen = false
        path = emptyList()
    }

    /** Back to the start, with nothing open. */
    fun reset() {
        flow = null
        closeSettings()
        selected = null
        deleting = null
        trashed = null
    }

    fun open(page: Page) {
        path = path + page
    }

    fun back() {
        if (path.isNotEmpty()) path = path.dropLast(1)
    }

    /** A setup key or QR code is only shown after a fresh unlock. */
    fun reveal(id: String, qr: Boolean) {
        scope.launch { if (unlock("Show this code's secret")) flow = Flow.Reveal(id, qr) }
    }

    /** Export needs a fresh unlock first. */
    fun openExport(encrypted: Boolean = false) {
        scope.launch {
            if (unlock("Export your codes")) {
                settingsOpen = true
                path = if (encrypted) listOf(Page.Export, Page.ExportEncrypted) else listOf(Page.Export)
            }
        }
    }
}
