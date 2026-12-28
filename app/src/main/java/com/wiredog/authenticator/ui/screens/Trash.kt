package com.wiredog.authenticator.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.wiredog.authenticator.app.LocalModel
import com.wiredog.authenticator.core.Entry
import com.wiredog.authenticator.core.Merge
import com.wiredog.authenticator.ui.components.AlertPanel
import com.wiredog.authenticator.ui.components.BottomSheet
import com.wiredog.authenticator.ui.components.FieldIcon
import com.wiredog.authenticator.ui.components.Footnote
import com.wiredog.authenticator.ui.components.Hero
import com.wiredog.authenticator.ui.components.ListGroup
import com.wiredog.authenticator.ui.components.ListRow
import com.wiredog.authenticator.ui.components.SiteIcon
import com.wiredog.authenticator.ui.components.listRow
import com.wiredog.authenticator.ui.components.tap
import com.wiredog.authenticator.ui.theme.Icon
import com.wiredog.authenticator.ui.theme.Txt
import com.wiredog.authenticator.ui.theme.WD
import com.wiredog.authenticator.ui.theme.WDIcon

private fun daysLeft(entry: Entry) = maxOf(1, Merge.daysLeft(entry.trashed ?: 0))

@Composable
fun TrashScreen(root: Boolean) {
    val model = LocalModel.current
    var chosen by remember { mutableStateOf<String?>(null) }
    var deleting by remember { mutableStateOf<String?>(null) }
    val trash = model.trash

    SettingsPage("Trash", root = root, overlay = {
        BottomSheet(trash.firstOrNull { it.id == chosen }, { chosen = null }) { entry ->
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 20.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                SiteIcon(entry, 40.dp)
                Column(Modifier.weight(1f)) {
                    Txt(entry.title, 17f, weight = FontWeight.SemiBold)
                    Txt("${plural(daysLeft(entry), "day")} left", 14f, color = WD.textSoft)
                }
                FieldIcon(Icon.CLOSE, "Close", 20f, WD.white, box = 44) { chosen = null }
            }
            ListGroup {
                ListRow("Put back", icon = Icon.RETRY, accessory = null) {
                    model.putBack(entry.id)
                    chosen = null
                }
                ListRow("Delete for good", icon = Icon.TRASH, accessory = null, destructive = true) {
                    chosen = null
                    deleting = entry.id
                }
            }
        }
        deleting?.let { id ->
            AlertPanel(
                title = "Delete ${trash.firstOrNull { it.id == id }?.title ?: ""} for good?",
                message = "You can't undo this. If 2FA is still on for this site, you could be locked out.",
                confirmTitle = "Delete for good",
                onCancel = { deleting = null },
                onConfirm = {
                    model.deleteForGood(id)
                    deleting = null
                },
            )
        }
    }) {
        if (trash.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Hero("Trash is empty", "Deleted codes wait here for 30 days, in case you need one back.", Icon.TRASH, WD.text2)
            }
        } else {
            PageBody {
                ListGroup {
                    trash.forEach { entry ->
                        Row(
                            Modifier.tap { chosen = entry.id }.listRow(),
                            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            SiteIcon(entry)
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Txt(entry.title, 17f)
                                val left = "${plural(daysLeft(entry), "day")} left"
                                Txt(if (entry.subtitle.isEmpty()) left else "${entry.subtitle}, $left", 13f, color = WD.text2)
                            }
                            WDIcon(Icon.CHEVRON_RIGHT, 16f, WD.text2)
                        }
                    }
                }
                Footnote("Codes here can't be used to sign in. Each one is deleted for good after 30 days.")
            }
        }
    }
}
