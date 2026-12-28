package com.wiredog.authenticator.ui.screens

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.wiredog.authenticator.app.Flow
import com.wiredog.authenticator.app.LocalModel
import com.wiredog.authenticator.app.LocalRouter
import com.wiredog.authenticator.core.Entry
import com.wiredog.authenticator.core.OtpKind
import com.wiredog.authenticator.services.BackupStatus
import com.wiredog.authenticator.ui.components.ActionScreen
import com.wiredog.authenticator.ui.components.BannerKind
import com.wiredog.authenticator.ui.components.BlueButton
import com.wiredog.authenticator.ui.components.ButtonKind
import com.wiredog.authenticator.ui.components.CodeCard
import com.wiredog.authenticator.ui.components.FieldIcon
import com.wiredog.authenticator.ui.components.Hero
import com.wiredog.authenticator.ui.components.LinkButton
import com.wiredog.authenticator.ui.components.NavIconButton
import com.wiredog.authenticator.ui.components.SearchField
import com.wiredog.authenticator.ui.components.WDButton
import com.wiredog.authenticator.ui.components.bannerBackground
import com.wiredog.authenticator.ui.components.everySecond
import com.wiredog.authenticator.ui.components.spokenLabel
import com.wiredog.authenticator.ui.components.tap
import com.wiredog.authenticator.ui.theme.Icon
import com.wiredog.authenticator.ui.theme.Txt
import com.wiredog.authenticator.ui.theme.WD
import com.wiredog.authenticator.ui.theme.WDIcon
import com.wiredog.authenticator.ui.theme.wdColumn
import kotlinx.coroutines.launch
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState

/** The home screen. */
@Composable
fun CodeListScreen(twoColumns: Boolean) {
    val model = LocalModel.current
    val router = LocalRouter.current
    val focusManager = LocalFocusManager.current
    val keyboard = LocalConfiguration.current.keyboard == android.content.res.Configuration.KEYBOARD_QWERTY && !model.isDemo
    var query by remember { mutableStateOf("") }
    var searching by remember { mutableStateOf(false) }
    val search = remember { FocusRequester() }
    val screen = remember { FocusRequester() }
    /** The card whose Delete tile is showing. */
    var swiped by remember { mutableStateOf<String?>(null) }
    val live = model.live
    val entries = model.search(query)

    fun endSearch() {
        query = ""
        focusManager.clearFocus()
    }

    fun step(by: Int) {
        val index = entries.indexOfFirst { it.id == router.selected }
        val next = if (index < 0) 0 else (index + by).coerceIn(0, maxOf(entries.size - 1, 0))
        entries.getOrNull(next)?.let { router.selected = it.id }
    }

    LaunchedEffect(Unit) {
        if (twoColumns && router.selected == null) router.selected = model.live.firstOrNull()?.id
        if (keyboard) screen.requestFocus()
    }
    if (searching || query.isNotEmpty()) androidx.activity.compose.BackHandler { endSearch() }

    Box(
        Modifier.screenBackground().safe()
            // Arrows move, Enter copies, Ctrl+F searches.
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown || router.locked || router.flow != null) return@onPreviewKeyEvent false
                when {
                    event.isCtrlPressed && event.key == Key.F -> search.requestFocus()
                    event.key == Key.DirectionUp -> step(-1)
                    event.key == Key.DirectionDown -> step(1)
                    event.key == Key.Enter && router.selected != null -> model.copy(router.selected!!)
                    else -> return@onPreviewKeyEvent false
                }
                true
            }
            .focusRequester(screen).focusable(),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(if (twoColumns) Modifier.fillMaxSize() else Modifier.fillMaxSize().wdColumn()) {
            Row(
                Modifier.fillMaxWidth().padding(start = 20.dp, end = 10.dp, top = 4.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Txt("Codes", 32f, Modifier.weight(1f).semantics { heading() }, weight = FontWeight.Bold, maxLines = 1)
                NavIconButton(Icon.PLUS, "Add a code") { router.flow = Flow.Add(false) }
                NavIconButton(Icon.GEAR, "Settings") { router.openSettings() }
            }
            if (live.isEmpty()) {
                EmptyList()
                return@Column
            }
            Row(
                Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                SearchField(
                    query, { query = it; swiped = null }, search, searching, { searching = it }, Modifier.weight(1f),
                    hint = if (keyboard) "Ctrl+F" else null,
                )
                if (searching || query.isNotEmpty()) BlueButton("Cancel") { endSearch() }
            }
            if (entries.isEmpty()) {
                NoResults(query)
            } else {
                Cards(entries, twoColumns, query.isEmpty(), swiped) { swiped = it }
            }
        }
    }
}

@Composable
private fun Cards(entries: List<Entry>, twoColumns: Boolean, whole: Boolean, swiped: String?, onSwiped: (String?) -> Unit) {
    val model = LocalModel.current
    val router = LocalRouter.current
    val focus = LocalFocusManager.current
    val haptic = LocalHapticFeedback.current
    val state = rememberLazyListState()
    // The order on screen while a card is being dragged.
    var shown by remember { mutableStateOf(entries) }
    var dragging by remember { mutableStateOf(false) }
    if (!dragging && shown != entries) shown = entries
    val reorder = rememberReorderableLazyListState(state) { from, to ->
        val list = shown.toMutableList()
        val a = list.indexOfFirst { it.id == from.key }
        val b = list.indexOfFirst { it.id == to.key }
        if (a >= 0 && b >= 0) {
            list.add(b, list.removeAt(a))
            shown = list
        }
    }
    val swipedNow by rememberUpdatedState(swiped)
    // Scrolling by hand closes the tile and the keyboard.
    val scrolling = remember {
        object : NestedScrollConnection {
            override fun onPreScroll(available: androidx.compose.ui.geometry.Offset, source: NestedScrollSource): androidx.compose.ui.geometry.Offset {
                if (source == NestedScrollSource.UserInput && kotlin.math.abs(available.y) > 1f) {
                    if (swipedNow != null) onSwiped(null)
                    focus.clearFocus()
                }
                return androidx.compose.ui.geometry.Offset.Zero
            }
        }
    }
    LaunchedEffect(router.selected) {
        val index = entries.indexOfFirst { it.id == router.selected }
        val visible = state.layoutInfo.visibleItemsInfo
        if (index >= 0 && visible.isNotEmpty() && visible.none { it.key == router.selected }) state.animateScrollToItem(index)
    }

    LazyColumn(
        Modifier.fillMaxSize().nestedScroll(scrolling), state,
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (whole && model.noticeHiddenUntil < System.currentTimeMillis() && model.backup.status !is BackupStatus.Safe) {
            item("notice") { BackupNotice() }
        }
        items(shown, key = { it.id }) { entry ->
            ReorderableItem(reorder, key = entry.id) { _ ->
                // Hold a card to drag it. Not while searching, when some codes are missing.
                val drag = if (whole) {
                    Modifier.longPressDraggableHandle(
                        onDragStarted = {
                            dragging = true
                            onSwiped(null)
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        },
                        onDragStopped = {
                            val live = model.live
                            val source = live.indexOfFirst { it.id == entry.id }
                            val now = shown.indexOfFirst { it.id == entry.id }
                            if (source >= 0 && now >= 0 && now != source) {
                                model.reorder(source, if (now > source) now + 1 else now)
                            }
                            shown = model.live
                            dragging = false
                        },
                    )
                } else Modifier
                SwipeToDelete(entry.id, swiped, onSwiped, onDelete = { router.deleting = entry.id }) {
                    CardButton(entry, twoColumns, drag)
                }
            }
        }
    }
}

/**
 * Swiping left uncovers a red Delete tile with the card's height and corners. Only a tap on the tile deletes; a long
 * pull stops at the tile. `open` is shared by the whole list, so one card is open at a time.
 */
@Composable
private fun SwipeToDelete(id: String, open: String?, onOpen: (String?) -> Unit, onDelete: () -> Unit, content: @Composable () -> Unit) {
    val density = LocalDensity.current
    val tile = with(density) { 88.dp.toPx() }
    val rest = with(density) { 96.dp.toPx() }
    val most = with(density) { 110.dp.toPx() }
    val offset = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val isOpen by rememberUpdatedState(open == id)
    val anyOpen by rememberUpdatedState(open != null)

    fun settle(toOpen: Boolean) {
        scope.launch { offset.animateTo(if (toOpen) -rest else 0f, tween(220)) }
    }
    LaunchedEffect(open) { if (open != id) offset.animateTo(0f, tween(220)) }

    Box(
        Modifier.pointerInput(id) {
            var travel = 0f
            var velocity = 0f
            var last = 0L
            detectHorizontalDragGestures(
                onDragStart = {
                    travel = offset.value
                    velocity = 0f
                    if (anyOpen && !isOpen) onOpen(null)
                },
                onDragEnd = {
                    // A quick flick counts as a longer pull.
                    val toOpen = travel + velocity * 100 < -rest / 2
                    onOpen(if (toOpen) id else null)
                    settle(toOpen)
                },
                onDragCancel = { settle(isOpen) },
            ) { change, amount ->
                change.consume()
                val elapsed = change.uptimeMillis - last
                if (elapsed in 1..100) velocity = amount / elapsed
                last = change.uptimeMillis
                travel = (travel + amount).coerceIn(-most, 0f)
                scope.launch { offset.snapTo(travel) }
            }
        },
    ) {
        if (offset.value < 0f) {
            Box(Modifier.matchParentSize(), contentAlignment = Alignment.CenterEnd) {
                Column(
                    Modifier.width(88.dp).fillMaxHeight().background(WD.red, RoundedCornerShape(12.dp))
                        .tap {
                            onOpen(null)
                            onDelete()
                        }
                        .padding(horizontal = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically),
                ) {
                    WDIcon(Icon.TRASH, 24f, WD.ink, bold = true)
                    Txt("Delete", 15f, color = WD.ink, weight = FontWeight.SemiBold, maxLines = 1)
                }
            }
        }
        Box(Modifier.offset { IntOffset(offset.value.toInt(), 0) }) {
            content()
            // While a card is open, a tap on any card only closes it.
            if (open != null) Box(Modifier.matchParentSize().tap { onOpen(null) }.clearAndSetSemantics {})
        }
    }
}

/** A code card with its gestures: tap the code to copy, tap elsewhere to edit. Holding it drags it. */
@Composable
private fun CardButton(entry: Entry, twoColumns: Boolean, drag: Modifier) {
    val model = LocalModel.current
    val router = LocalRouter.current
    val now = everySecond()

    fun copy() {
        router.selected = entry.id
        model.tap(entry.id)
    }

    /** The card away from the code. With two columns, the right one already shows the code and its Edit row. */
    fun open() {
        if (twoColumns) router.selected = entry.id else router.flow = Flow.Edit(entry.id)
    }

    fun move(by: Int) {
        val from = model.live.indexOfFirst { it.id == entry.id }
        if (from >= 0) model.reorder(from, if (by < 0) from - 1 else from + 2)
    }

    val spoken = spokenLabel(entry, now, model.isHidden(entry.id))
    Box(
        drag.tap { open() }.semantics {
            contentDescription = spoken
            onClick("Copy") {
                copy()
                true
            }
            customActions = buildList {
                add(CustomAccessibilityAction("Edit") { router.flow = Flow.Edit(entry.id); true })
                add(CustomAccessibilityAction("Delete") { router.deleting = entry.id; true })
                if (entry.otpKind == OtpKind.HOTP) add(CustomAccessibilityAction("New code") { model.nextCounter(entry.id); true })
                // Dragging, without the drag.
                add(CustomAccessibilityAction("Move up") { move(-1); true })
                add(CustomAccessibilityAction("Move down") { move(1); true })
            }
        },
    ) {
        Box(Modifier.clearAndSetSemantics {}) {
            CodeCard(
                entry, now, hidden = model.isHidden(entry.id), copied = model.copiedId == entry.id,
                selected = twoColumns && router.selected == entry.id,
                onNewCode = { model.nextCounter(entry.id) }, onCopy = ::copy,
            )
        }
    }
}

@Composable
private fun EmptyList() {
    val router = LocalRouter.current
    ActionScreen {
        Hero(
            "Add your first code", "A website shows you a QR code when you turn on 2FA. Scan it here.",
            icon = Icon.QR, color = WD.text2,
        )
        Column(
            Modifier.padding(horizontal = 32.dp), horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            WDButton("Scan a QR code", icon = Icon.QR) { router.flow = Flow.Add(false) }
            WDButton("Type the setup key", kind = ButtonKind.SECONDARY) { router.flow = Flow.Add(true) }
            LinkButton("Restore or import") { router.flow = Flow.ImportCodes }
        }
    }
}

@Composable
private fun NoResults(query: String) {
    val router = LocalRouter.current
    ActionScreen {
        Hero("No match for \"$query\"", "Check the spelling, or add it as a new code.", icon = Icon.SEARCH, color = WD.text2)
        WDButton("Add a code", kind = ButtonKind.SECONDARY, icon = Icon.PLUS, compact = true) { router.flow = Flow.Add(false) }
    }
}

/** Sits above the list, scrolls with it, and can be hidden for a while. Never a popup. */
@Composable
private fun BackupNotice() {
    val model = LocalModel.current
    val router = LocalRouter.current
    val scope = rememberCoroutineScope()

    @Composable
    fun notice(kind: BannerKind, icon: Icon, title: String, message: String, action: String, days: Int, run: () -> Unit) {
        Row(Modifier.bannerBackground(kind), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            WDIcon(icon, 18f, kind.iconColor)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Txt(title, 14f, weight = FontWeight.SemiBold)
                Txt(message, 13f, color = WD.textSoft)
                Row(
                    Modifier.tap(onClick = run).heightIn(min = 32.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Txt(action, 14f, weight = FontWeight.SemiBold)
                    WDIcon(Icon.CHEVRON_RIGHT, 12f)
                }
            }
            FieldIcon(Icon.CLOSE, "Hide this notice", 16f, WD.textSoft, box = 32) {
                model.noticeHiddenUntil = System.currentTimeMillis() + days * 86_400_000L
            }
        }
    }

    when (model.backup.status) {
        BackupStatus.Off -> notice(
            BannerKind.WARNING, Icon.WARNING, "Your codes have no backup", "If you lose this device, nobody can get them back.",
            "Set up backup", 14,
        ) { router.openBackupSetup(model.hasSecrets) }
        BackupStatus.Failed -> notice(
            BannerKind.ERROR, Icon.RETRY, "Last backup failed", "Your codes are still safe on this device.", "Try again", 1,
        ) { scope.launch { runCatching { model.backup.write(model.records) } } }
        is BackupStatus.OnDevice -> notice(
            BannerKind.WARNING, Icon.PHONE, "Your backup is only on this device", "Save a copy somewhere else too.", "Save a copy", 14,
        ) { router.openExport() }
        is BackupStatus.Unknown -> notice(
            BannerKind.WARNING, Icon.PHONE, "Check where your backup is", "We can't tell if it survives losing this device.",
            "Save a copy", 30,
        ) { router.openExport() }
        is BackupStatus.Safe -> {}
    }
}
