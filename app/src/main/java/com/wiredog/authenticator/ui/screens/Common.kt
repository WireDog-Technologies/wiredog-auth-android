package com.wiredog.authenticator.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.wiredog.authenticator.ui.theme.Txt
import com.wiredog.authenticator.ui.theme.WD

/** Inside the system bars and above the keyboard. */
@Composable
fun Modifier.safe(): Modifier = windowInsetsPadding(WindowInsets.safeDrawing)

/** A full screen with the app's background. Sheets and alerts go in the same box, over the padded content. */
fun Modifier.screenBackground(): Modifier = fillMaxSize().background(WD.bg)

fun plural(count: Int, one: String, many: String = "${one}s") = "$count ${if (count == 1) one else many}"

@Composable
fun NumberedStep(number: Int, text: String, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth().semantics(mergeDescendants = true) {}, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(Modifier.size(26.dp).background(WD.secondary, CircleShape), contentAlignment = Alignment.Center) {
            Txt("$number", 14f, weight = FontWeight.Bold)
        }
        Txt(text, 17f, Modifier.weight(1f), color = WD.textSoft)
    }
}
