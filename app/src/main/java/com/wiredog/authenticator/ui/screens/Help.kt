package com.wiredog.authenticator.ui.screens

import androidx.activity.compose.BackHandler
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.wiredog.authenticator.app.LocalRouter
import com.wiredog.authenticator.app.Page
import com.wiredog.authenticator.ui.components.ListGroup
import com.wiredog.authenticator.ui.components.ListRow
import com.wiredog.authenticator.ui.components.NavBar
import com.wiredog.authenticator.ui.theme.Txt
import com.wiredog.authenticator.ui.theme.WD
import com.wiredog.authenticator.ui.theme.wdColumn

sealed interface Block {
    data class Text(val text: String) : Block
    data class Heading(val text: String) : Block
    data class Step(val number: Int, val text: String) : Block
}

private fun text(value: String) = Block.Text(value)
private fun heading(value: String) = Block.Heading(value)
private fun step(number: Int, value: String) = Block.Step(number, value)

enum class HelpTopic(val title: String, val blocks: List<Block>) {
    CODES(
        "My codes don't work",
        listOf(
            text("Codes depend on the time. If your device's clock is even a minute off, websites turn them down."),
            heading("Set the clock"),
            step(1, "Open the Settings app."), step(2, "Tap System, then Date & time."), step(3, "Turn on Set time automatically."),
            heading("Only one site turns you down?"),
            text("Check that you picked the right account. If it still fails, use that site's recovery codes, then set up 2FA there again."),
        ),
    ),
    NEW_DEVICE(
        "I'm getting a new device",
        listOf(
            text("Keep your old device until you've checked a code on the new one."),
            heading("Move your codes"),
            step(1, "On the new device, install the app and choose Move from my old device."),
            step(2, "On the old device, go to Settings, then Move to a new device."),
            step(3, "Scan, then check one code on a website."),
            heading("No working camera?"),
            text("On the old device, export an encrypted file. On the new one, choose Restore or import."),
        ),
    ),
    LOST(
        "I lost my device",
        listOf(
            heading("If you have a backup somewhere else"),
            step(1, "Install the app on another device."), step(2, "Choose Restore or import, then your backup file."),
            step(3, "Enter your backup password."),
            heading("If you don't"),
            text("Your codes can't be recovered, by us or anyone else. Sign in to each site with its recovery codes, or ask its support to reset 2FA."),
            heading("If the device was stolen"),
            text("Use Google's Find Hub to lock or erase it, and reset 2FA on your important sites."),
        ),
    ),
    PASSWORD(
        "I forgot my backup password",
        listOf(
            text("Nobody can recover a backup password, including us."),
            heading("If you still have your device"),
            text("Go to Settings, then Backup, then Change backup password. A new backup is written with the new password."),
            heading("If you've lost the device too"),
            text("The backup can't be opened. Use each site's recovery codes."),
        ),
    ),
    PRIVACY(
        "What WireDog can see",
        listOf(
            text("Nothing from this app. This version has no account, no server, no analytics and no crash reporting."),
            text("Your codes stay on this device, and in the backup folder you choose. Backup files are encrypted with your password."),
            text("If you choose a cloud folder, that company stores the encrypted file."),
            text("If you turn on AutoFill, a code goes into another app or website only when you pick it."),
        ),
    ),
}

@Composable
private fun HelpList(select: (HelpTopic) -> Unit) {
    ListGroup { HelpTopic.entries.forEach { topic -> ListRow(topic.title) { select(topic) } } }
}

@Composable
fun HelpScreen(root: Boolean) {
    val router = LocalRouter.current
    SettingsPage("Help", root = root) { PageBody { HelpList { router.open(Page.Article(it)) } } }
}

@Composable
fun ArticleScreen(topic: HelpTopic) {
    SettingsPage(back = "Help") { ArticleBody(topic) }
}

@Composable
private fun ArticleBody(topic: HelpTopic) {
    Column(
        Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(start = 20.dp, end = 20.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Txt(topic.title, 28f, Modifier.semantics { heading() }, weight = FontWeight.Bold)
        topic.blocks.forEach { block ->
            when (block) {
                is Block.Text -> Txt(block.text, 17f, color = WD.textSoft, lineSpacing = 3f)
                is Block.Heading -> Txt(block.text, 17f, Modifier.padding(top = 8.dp), weight = FontWeight.SemiBold)
                is Block.Step -> NumberedStep(block.number, block.text)
            }
        }
    }
}

/** Help from a screen that has no Settings behind it, such as "codes can't be opened". */
@Composable
fun HelpFlow() {
    val router = LocalRouter.current
    var topic by remember { mutableStateOf<HelpTopic?>(null) }
    Box(Modifier.screenBackground()) {
        Column(Modifier.fillMaxSize().safe().wdColumn()) {
            val chosen = topic
            if (chosen != null) {
                BackHandler { topic = null }
                NavBar(backTitle = "Help") { topic = null }
                ArticleBody(chosen)
            } else {
                NavBar("Help", "Back") { router.flow = null }
                Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) { HelpList { topic = it } }
            }
        }
    }
}
