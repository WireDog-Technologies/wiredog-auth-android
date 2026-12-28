package com.wiredog.authenticator.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.wiredog.authenticator.app.Flow
import com.wiredog.authenticator.app.LocalModel
import com.wiredog.authenticator.app.LocalRouter
import com.wiredog.authenticator.core.Entry
import com.wiredog.authenticator.core.Otp
import com.wiredog.authenticator.core.OtpKind
import com.wiredog.authenticator.ui.components.ButtonKind
import com.wiredog.authenticator.ui.components.CountdownBlocks
import com.wiredog.authenticator.ui.components.Hero
import com.wiredog.authenticator.ui.components.ListGroup
import com.wiredog.authenticator.ui.components.ListRow
import com.wiredog.authenticator.ui.components.SiteIcon
import com.wiredog.authenticator.ui.components.WDButton
import com.wiredog.authenticator.ui.components.everySecond
import com.wiredog.authenticator.ui.components.tap
import com.wiredog.authenticator.ui.theme.Icon
import com.wiredog.authenticator.ui.theme.Mono
import com.wiredog.authenticator.ui.theme.Txt
import com.wiredog.authenticator.ui.theme.WD

/** The right-hand column on a tablet (design board 09). */
@Composable
fun DetailScreen() {
    val model = LocalModel.current
    val router = LocalRouter.current
    val entry = model.entry(router.selected)
    Box(Modifier.screenBackground().safe(), contentAlignment = Alignment.Center) {
        if (entry == null) {
            Hero("No code selected", "Choose a code on the left.", icon = Icon.QR, color = WD.text2)
            return@Box
        }
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).wrapContentWidth().widthIn(max = 424.dp)
                .padding(24.dp).padding(top = 60.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            SiteIcon(entry, 72.dp)
            Txt(entry.title, 28f, weight = FontWeight.Bold, align = TextAlign.Center)
            if (entry.subtitle.isNotEmpty()) Txt(entry.subtitle, 17f, color = WD.text2)
            Large(entry)
            val copied = model.copiedId == entry.id
            WDButton(if (copied) "Copied" else "Copy code", icon = if (copied) Icon.CHECK else Icon.COPY) { model.copy(entry.id) }
            if (entry.otpKind == OtpKind.HOTP) {
                WDButton("New code", kind = ButtonKind.TONAL, icon = Icon.RETRY) { model.nextCounter(entry.id) }
            }
            ListGroup(Modifier.padding(top = 4.dp), margin = 0.dp) {
                ListRow("Edit", icon = Icon.EDIT) { router.flow = Flow.Edit(entry.id) }
                ListRow("Show QR code", icon = Icon.QR) { router.reveal(entry.id, true) }
                ListRow("Delete", icon = Icon.TRASH, accessory = null, destructive = true) { router.deleting = entry.id }
            }
        }
    }
}

@Composable
private fun Large(entry: Entry) {
    val model = LocalModel.current
    val now = everySecond()
    val seconds = Otp.secondsLeft(now, maxOf(entry.period, 1))
    Column(
        Modifier.fillMaxWidth().padding(bottom = 4.dp), horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        val code = entry.code(now)
        if (model.isHidden(entry.id)) {
            Txt("Tap to show", 20f, Modifier.tap { model.revealed = model.revealed + entry.id }.padding(vertical = 20.dp), color = WD.blue)
        } else if (code != null) {
            Mono(Otp.split(code), 56f, color = if (entry.otpKind == OtpKind.TOTP && seconds <= 5) WD.yellow else WD.white, maxLines = 1)
        }
        if (entry.otpKind == OtpKind.TOTP) {
            CountdownBlocks(seconds, entry.period, 6.dp)
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Txt("$seconds seconds left", 15f, Modifier.weight(1f), color = WD.text2)
                val next = entry.nextCode(now)
                if (!model.isHidden(entry.id) && next != null) {
                    Txt("Next", 15f, color = WD.text2)
                    Mono(Otp.split(next), 16f, color = WD.text2)
                }
            }
        }
    }
}
