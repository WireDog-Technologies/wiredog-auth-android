package com.wiredog.authenticator.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.wiredog.authenticator.app.Flow
import com.wiredog.authenticator.app.LocalHost
import com.wiredog.authenticator.app.LocalModel
import com.wiredog.authenticator.app.LocalRouter
import com.wiredog.authenticator.app.Page
import com.wiredog.authenticator.ui.components.AlertPanel
import com.wiredog.authenticator.ui.components.PrivacyCover
import com.wiredog.authenticator.ui.components.blockTouches
import com.wiredog.authenticator.ui.theme.WD

@Composable
fun RootScreen() {
    val model = LocalModel.current
    val router = LocalRouter.current
    val host = LocalHost.current
    val focus = LocalFocusManager.current

    LaunchedEffect(router.locked) { if (router.locked) focus.clearFocus(force = true) }

    // The offer waits until the person has finished adding.
    val flow = router.flow
    var had by remember { mutableStateOf(false) }
    LaunchedEffect(flow == null) {
        if (flow != null) {
            had = true
        } else if (had) {
            had = false
            host.offerAutoFill()
            if (model.takeJustAdded()) host.askForReview()
        }
    }
    var wasSettings by remember { mutableStateOf(router.settingsOpen) }
    LaunchedEffect(router.settingsOpen) {
        if (wasSettings && !router.settingsOpen) host.askForReview()
        wasSettings = router.settingsOpen
    }

    Box(Modifier.screenBackground()) {
        val covered = router.locked || router.flow != null
        Box(if (covered) Modifier.fillMaxSize().clearAndSetSemantics {} else Modifier.fillMaxSize()) {
            when {
                model.erasing -> ErasingScreen()
                model.problem != null -> ProblemScreen(model.problem!!)
                !model.onboarded -> OnboardingScreen()
                else -> MainScreen()
            }
        }
        FlowHost()
        if (model.saveFailed) {
            AlertPanel(
                title = "Couldn't save",
                message = "Your change wasn't saved. Your codes are as they were. Check that the device has free space.",
                confirmTitle = "OK", cancelTitle = null, destructive = false,
                onConfirm = { model.saveFailed = false }, onCancel = { model.saveFailed = false },
            )
        }
        if (router.locked) {
            BackHandler { host.moveTaskToBack(true) }
            Box(Modifier.screenBackground().blockTouches()) {
                LockedScreen(host.failedToUnlock) { host.unlock() }
            }
        } else if (host.covered) {
            PrivacyCover()
        }
    }
}

@Composable
private fun FlowHost() {
    val router = LocalRouter.current
    val flow = router.flow
    // Kept while the screen slides away.
    var last by remember { mutableStateOf(flow) }
    if (flow != null) last = flow
    val phone = LocalConfiguration.current.smallestScreenWidthDp < 600
    if (flow != null) BackHandler { router.flow = null }

    AnimatedVisibility(
        flow != null, enter = slideInVertically(tween(300)) { it }, exit = slideOutVertically(tween(250)) { it },
    ) {
        val shown = router.flow ?: last ?: return@AnimatedVisibility
        key(shown) {
            if (shown is Flow.Edit && phone) {
                EditSheet(shown.id)
            } else {
                Box(Modifier.screenBackground().blockTouches()) { FlowScreen(shown) }
            }
        }
    }
}

/** On a phone, Edit is a sheet that can be swiped away, unless that would throw away changes. */
@Composable
private fun EditSheet(id: String) {
    val router = LocalRouter.current
    var mayClose by remember { mutableStateOf(true) }
    var dragged by remember { mutableFloatStateOf(0f) }
    val shown by animateFloatAsState(dragged, label = "sheet")
    Box(Modifier.fillMaxSize().background(WD.scrim).blockTouches()) {
        Column(
            Modifier.statusBarsPadding().padding(top = 8.dp).offset { IntOffset(0, shown.toInt()) }.fillMaxSize()
                .clip(RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp)).background(WD.bg)
                .windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime)),
        ) {
            Box(
                Modifier.fillMaxWidth().draggable(
                    rememberDraggableState { dragged = (dragged + it).coerceAtLeast(0f) },
                    Orientation.Vertical,
                    onDragStopped = { velocity ->
                        if (mayClose && (dragged > 300f || velocity > 1500f)) router.flow = null else dragged = 0f
                    },
                ).padding(vertical = 8.dp),
                contentAlignment = Alignment.Center,
            ) {
                Box(Modifier.size(36.dp, 5.dp).clip(CircleShape).background(WD.outline))
            }
            EditScreen(id, onMayClose = { mayClose = it })
        }
    }
}

@Composable
private fun FlowScreen(flow: Flow) {
    when (flow) {
        is Flow.Add -> AddCodeFlow(flow.typing)
        is Flow.Edit -> Box(Modifier.safe()) { EditScreen(flow.id) {} }
        is Flow.Reveal -> {
            val router = LocalRouter.current
            RevealScreen(flow.id, flow.qr) { router.flow = null }
        }
        Flow.BackupSetup -> BackupSetupFlow()
        Flow.ChangePassword -> ChangePasswordScreen()
        Flow.MoveSend -> MoveSendFlow()
        Flow.MoveReceive -> MoveReceiveFlow()
        Flow.Restore -> Box(Modifier.safe()) { RestoreFlow() }
        Flow.ImportCodes -> ImportFlow()
        Flow.Help -> HelpFlow()
        Flow.AutoFillOffer -> AutoFillOfferScreen()
        Flow.Erase -> EraseScreen()
    }
}

/** One column on a phone or a narrow window, two on a tablet. */
@Composable
private fun MainScreen() {
    val router = LocalRouter.current
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val wide = maxWidth >= 700.dp
        if (wide) {
            if (router.settingsOpen) BackHandler { if (router.path.size > 1) router.back() else router.closeSettings() }
            Row(Modifier.fillMaxSize()) {
                Box(Modifier.width(380.dp).fillMaxHeight()) {
                    if (router.settingsOpen) SettingsHome(wide = true) else CodeListScreen(twoColumns = true)
                }
                Box(Modifier.width(1.dp).fillMaxHeight().background(WD.divider))
                Box(Modifier.weight(1f).fillMaxHeight()) {
                    if (router.settingsOpen) {
                        // The first page sits at the root of the right-hand column, so it has no back button.
                        PageScreen(router.path.lastOrNull() ?: Page.Backup, root = router.path.size <= 1)
                    } else {
                        DetailScreen()
                    }
                }
            }
        } else {
            if (router.settingsOpen) BackHandler { if (router.path.isEmpty()) router.closeSettings() else router.back() }
            when {
                !router.settingsOpen -> CodeListScreen(twoColumns = false)
                router.path.isEmpty() -> SettingsHome(wide = false)
                else -> PageScreen(router.path.last())
            }
        }
        CodeOverlays()
    }
}

/** A page inside Settings, with its bar. */
@Composable
fun PageScreen(page: Page, root: Boolean = false) {
    key(page) {
        when (page) {
            Page.Backup -> BackupSettingsScreen(root)
            Page.AppLock -> AppLockScreen(root)
            Page.LockDelay -> LockDelayScreen()
            Page.Trash -> TrashScreen(root)
            Page.Imports -> ImportScreen(root)
            is Page.ImportSteps -> ImportStepsScreen(page.source)
            Page.Export -> ExportScreen(root)
            Page.ExportEncrypted -> ExportEncryptedScreen()
            Page.Help -> HelpScreen(root)
            is Page.Article -> ArticleScreen(page.topic)
            Page.More -> MoreScreen(root)
            Page.About -> AboutScreen(root)
            Page.Licenses -> LicensesScreen()
            is Page.LicenseText -> LicenseScreen(page.license)
        }
    }
}
