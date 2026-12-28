package com.wiredog.authenticator.ui.screens

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.wiredog.authenticator.app.AppModel
import com.wiredog.authenticator.app.Flow
import com.wiredog.authenticator.app.LocalHost
import com.wiredog.authenticator.app.LocalModel
import com.wiredog.authenticator.app.LocalRouter
import com.wiredog.authenticator.app.Page
import com.wiredog.authenticator.core.Entry
import com.wiredog.authenticator.core.GoogleMigration
import com.wiredog.authenticator.core.Importer
import com.wiredog.authenticator.services.Qr
import com.wiredog.authenticator.services.readLimited
import com.wiredog.authenticator.ui.components.ActionScreen
import com.wiredog.authenticator.ui.components.Banner
import com.wiredog.authenticator.ui.components.BannerKind
import com.wiredog.authenticator.ui.components.ButtonKind
import com.wiredog.authenticator.ui.components.Footnote
import com.wiredog.authenticator.ui.components.Hero
import com.wiredog.authenticator.ui.components.LinkButton
import com.wiredog.authenticator.ui.components.ListGroup
import com.wiredog.authenticator.ui.components.ListRow
import com.wiredog.authenticator.ui.components.NavBar
import com.wiredog.authenticator.ui.components.ScannerArea
import com.wiredog.authenticator.ui.components.SectionHeader
import com.wiredog.authenticator.ui.components.SheetBar
import com.wiredog.authenticator.ui.components.WDButton
import com.wiredog.authenticator.ui.components.blockTouches
import com.wiredog.authenticator.ui.components.listRow
import com.wiredog.authenticator.ui.theme.Icon
import com.wiredog.authenticator.ui.theme.Txt
import com.wiredog.authenticator.ui.theme.WD
import com.wiredog.authenticator.ui.theme.wdColumn
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class SourceApp(val title: String, val steps: List<String>) {
    GOOGLE(
        "Google Authenticator",
        listOf(
            "Open Google Authenticator.", "Tap the menu, then Transfer accounts, then Export accounts.",
            "It shows one or more QR codes. Scan each one here.",
        ),
    ),
    // It has no export, so these move one code at a time (the banner says why).
    MICROSOFT(
        "Microsoft Authenticator",
        listOf(
            "Sign in to the website and open its security settings.",
            "Set up an authenticator app again. The website shows a new QR code.",
            "Here, tap + on the code list and scan it.",
            "Check that the new code works before you remove the old one from Microsoft Authenticator.",
        ),
    ),
    TWO_FAS(
        "2FAS",
        listOf("Open 2FAS and go to Settings.", "Choose 2FAS Backup, then Export. Leave the password off.", "Save the file, then choose it here."),
    ),
    AEGIS(
        "Aegis",
        listOf("Open Aegis and go to Settings.", "Choose Import & Export, then Export. Turn encryption off.", "Save the JSON file, then choose it here."),
    ),
    ENTE("Ente Auth", listOf("Open Ente Auth and go to Settings.", "Choose Data, then Export codes, as plain text.", "Save the file, then choose it here.")),
    PROTON("Proton Authenticator", listOf("Open Proton Authenticator and go to Settings.", "Choose Export.", "Save the file, then choose it here.")),
    BITWARDEN(
        "Bitwarden",
        listOf("Open Bitwarden and go to Settings.", "Choose Export. Pick a JSON or CSV file without a password.", "Save the file, then choose it here."),
    ),
    OTHER("Another app or a file", listOf("In your other app, export your codes as a text or JSON file without a password.", "Save the file, then choose it here."))
}

class ImportSummary(
    val added: List<Entry>,
    val alreadyHere: List<Entry>,
    val failed: List<Importer.Item.Failed>,
) {
    companion object {
        fun add(items: List<Importer.Item>, model: AppModel): ImportSummary {
            val result = model.addIncoming(items.filterIsInstance<Importer.Item.Code>().map { it.entry })
            return ImportSummary(result?.added ?: emptyList(), result?.alreadyHere ?: emptyList(), items.filterIsInstance<Importer.Item.Failed>())
        }
    }
}

@Composable
fun ImportScreen(root: Boolean) {
    val router = LocalRouter.current
    SettingsPage("Import", root = root) {
        ImportList({ router.open(Page.ImportSteps(it)) }) { router.flow = Flow.Restore }
    }
}

@Composable
private fun ImportList(select: (SourceApp) -> Unit, restore: () -> Unit) {
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(top = 4.dp, bottom = 24.dp)) {
        ListGroup(Modifier.padding(bottom = 8.dp)) { ListRow("A WireDog backup file", icon = Icon.FILE, onClick = restore) }
        Txt("Which app are your codes in now?", 16f, Modifier.padding(horizontal = 20.dp, vertical = 8.dp), color = WD.textSoft)
        ListGroup { SourceApp.entries.forEach { source -> ListRow(source.title) { select(source) } } }
        Footnote("Your old app keeps its codes. Importing only makes a copy.")
    }
}

@Composable
fun ImportStepsScreen(source: SourceApp) {
    val router = LocalRouter.current
    var summary by remember { mutableStateOf<ImportSummary?>(null) }
    val result = summary
    if (result != null) {
        val done = { router.path = listOf(Page.Imports) }
        BackHandler { done() }
        Box(Modifier.screenBackground().safe()) { ImportResultView(result, done) }
    } else {
        var scanning by remember { mutableStateOf(false) }
        val scan = remember { ScanState() }
        Box(Modifier.screenBackground()) {
            Column(Modifier.fillMaxSize().safe().wdColumn()) {
                PageBar(back = "Import")
                ImportSteps(source, scan, { scanning = true }) { summary = it }
            }
            if (scanning) Scanning(scan, { scanning = false }) { summary = it }
        }
    }
}

/** The Google codes scanned so far. A large list comes as several pictures. */
private class ScanState {
    var batches by mutableStateOf(emptyMap<Int, List<Importer.Item>>())
    var count by mutableStateOf(0)
    var error by mutableStateOf<String?>(null)

    /** False for a QR code that isn't part of a transfer. */
    fun receive(text: String): Boolean {
        val batch = GoogleMigration.parse(text) ?: return false
        error = null
        batches = batches + (batch.index to batch.items)
        count = batch.size
        return true
    }

    val isComplete get() = count > 0 && batches.size >= count

    fun take(): List<Importer.Item> = batches.keys.sorted().flatMap { batches.getValue(it) }.also { batches = emptyMap() }
}

@Composable
private fun Scanning(scan: ScanState, onClose: () -> Unit, onResult: (ImportSummary) -> Unit) {
    val model = LocalModel.current
    BackHandler { onClose() }
    Column(
        Modifier.fillMaxSize().background(WD.scannerBackground).blockTouches().safe(),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        SheetBar("Scan the QR codes", onClose, closeIcon = true)
        ScannerArea("Point your camera at each QR code in turn.", Modifier.weight(1f)) { text ->
            if (scan.receive(text) && scan.isComplete) {
                onClose()
                onResult(ImportSummary.add(scan.take(), model))
            }
        }
        if (scan.count > 1) Txt("Scanned ${scan.batches.size} of ${scan.count}", 20f, Modifier.padding(bottom = 24.dp), weight = FontWeight.Bold)
    }
}

@Composable
private fun ImportSteps(source: SourceApp, scan: ScanState, onScan: () -> Unit, onResult: (ImportSummary) -> Unit) {
    val model = LocalModel.current
    val host = LocalHost.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    fun finish() {
        if (scan.batches.isNotEmpty()) onResult(ImportSummary.add(scan.take(), model))
    }

    val file = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            try {
                val items = withContext(Dispatchers.IO) { Importer.read(context.contentResolver.readLimited(uri, Importer.MAX_BYTES)) }
                onResult(ImportSummary.add(items, model))
            } catch (failure: Importer.Failure) {
                scan.error = when (failure.problem) {
                    Importer.Problem.ENCRYPTED -> "That file has a password. Export it again without one, and delete it when you're done."
                    Importer.Problem.TOO_BIG -> "That file is too big."
                    Importer.Problem.NOTHING_FOUND -> "No codes were found in that file."
                }
            } catch (_: Exception) {
                scan.error = "No codes were found in that file."
            }
        }
    }
    val pictures = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia()) { uris: List<Uri> ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        scope.launch {
            val texts = withContext(Dispatchers.IO) { uris.flatMap { Qr.read(context, it) } }
            var found = false
            texts.forEach { if (scan.receive(it)) found = true }
            if (!found) scan.error = "Those pictures have no transfer QR code."
            else if (scan.isComplete) finish()
        }
    }

    ActionScreen(centered = false, actions = {
        if (source == SourceApp.GOOGLE) {
            WDButton("Scan the QR codes", icon = Icon.QR, onClick = onScan)
            WDButton("Choose pictures", kind = ButtonKind.SECONDARY, icon = Icon.IMAGE) {
                host.openingExternal()
                pictures.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
            }
            if (scan.batches.isNotEmpty()) LinkButton("Import what was scanned") { finish() }
        } else if (source != SourceApp.MICROSOFT) {
            WDButton("Choose a file", icon = Icon.FILE) {
                host.openingExternal()
                runCatching { file.launch(arrayOf("*/*")) }
            }
        }
    }) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Txt(source.title, 28f, weight = FontWeight.Bold)
            if (source == SourceApp.MICROSOFT) {
                Banner(
                    BannerKind.INFO,
                    "Microsoft Authenticator can't export codes, so there's no file to import. You can move them one website at a time.",
                    0.dp,
                )
            }
            source.steps.forEachIndexed { i, step -> NumberedStep(i + 1, step) }
            if (source == SourceApp.GOOGLE) {
                Banner(
                    BannerKind.INFO,
                    "Is it on this same device? If it lets you take screenshots, choose those pictures here and delete them afterward.",
                    0.dp,
                )
            }
            if (scan.count > 1) Txt("Scanned ${scan.batches.size} of ${scan.count}", 17f, weight = FontWeight.SemiBold)
            scan.error?.let { Banner(BannerKind.ERROR, it, 0.dp) }
        }
    }
}

private enum class Section { ADDED, HERE, FAILED }

@Composable
fun ImportResultView(summary: ImportSummary, onDone: () -> Unit) {
    var open by remember { mutableStateOf(Section.FAILED) }

    fun explain(reason: Importer.Reason) = when (reason) {
        Importer.Reason.BAD_KEY -> "Its setup key is damaged. Turn 2FA off and on again on that site to get a new one."
        Importer.Reason.UNSUPPORTED -> "This kind of code isn't supported. Keep it in your old app."
        Importer.Reason.NOT_A_CODE -> "This isn't a 2FA code."
    }

    @Composable
    fun names(title: String, rows: List<Pair<String, String>>) {
        if (rows.isEmpty()) return
        Column(Modifier.fillMaxWidth()) {
            SectionHeader(title)
            ListGroup {
                rows.forEach { (name, detail) ->
                    Column(Modifier.listRow(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Txt(name.ifEmpty { "Unnamed" }, 17f)
                        if (detail.isNotEmpty()) Txt(detail, 13f, color = WD.text2)
                    }
                }
            }
        }
    }

    ActionScreen(centered = false, actions = { WDButton("Done", onClick = onDone) }) {
        Hero("${plural(summary.added.size, "code")} added", icon = Icon.CHECK_CIRCLE, color = WD.green, modifier = Modifier.padding(top = 24.dp))
        ListGroup {
            ListRow("Added", icon = Icon.CHECK_CIRCLE, iconColor = WD.green, value = "${summary.added.size}") { open = Section.ADDED }
            ListRow("Already here", icon = Icon.COPY, value = "${summary.alreadyHere.size}") { open = Section.HERE }
            ListRow("Couldn't read", icon = Icon.WARNING, iconColor = WD.yellow, value = "${summary.failed.size}") { open = Section.FAILED }
        }
        when (open) {
            Section.ADDED -> names("Added", summary.added.map { it.title to it.subtitle })
            Section.HERE -> names("Already here", summary.alreadyHere.map { it.title to it.subtitle })
            Section.FAILED -> names("Couldn't read", summary.failed.map { it.name to explain(it.reason) })
        }
    }
}

private sealed interface ImportStep {
    data object Sources : ImportStep
    data class Steps(val source: SourceApp) : ImportStep
    data class Result(val summary: ImportSummary) : ImportStep
    data object Restore : ImportStep
}

/** "Restore or import", from the welcome screen and the empty list. */
@Composable
fun ImportFlow() {
    val model = LocalModel.current
    val router = LocalRouter.current
    var step by remember { mutableStateOf<ImportStep>(ImportStep.Sources) }
    var scanning by remember { mutableStateOf(false) }
    val scan = remember { ScanState() }

    Box(Modifier.screenBackground()) {
        Column(Modifier.fillMaxSize().safe().wdColumn()) {
            when (val current = step) {
                ImportStep.Sources -> {
                    NavBar("Restore or import", "Back") { router.flow = null }
                    ImportList({
                        scan.batches = emptyMap()
                        scan.count = 0
                        scan.error = null
                        step = ImportStep.Steps(it)
                    }) { step = ImportStep.Restore }
                }
                is ImportStep.Steps -> {
                    BackHandler { step = ImportStep.Sources }
                    NavBar(backTitle = "Import") { step = ImportStep.Sources }
                    ImportSteps(current.source, scan, { scanning = true }) { step = ImportStep.Result(it) }
                }
                is ImportStep.Result -> ImportResultView(current.summary) {
                    if (model.live.isNotEmpty()) model.onboarded = true
                    router.flow = null
                }
                ImportStep.Restore -> RestoreFlow { step = ImportStep.Sources }
            }
        }
        if (scanning) Scanning(scan, { scanning = false }) { step = ImportStep.Result(it) }
    }
}
