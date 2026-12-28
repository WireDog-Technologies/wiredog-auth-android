package com.wiredog.authenticator.autofill

import android.content.Intent
import android.os.Bundle
import android.view.WindowManager
import android.view.autofill.AutofillId
import android.view.autofill.AutofillManager
import android.view.autofill.AutofillValue
import android.service.autofill.Dataset
import android.widget.RemoteViews
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.SystemBarStyle
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.lifecycleScope
import com.wiredog.authenticator.R
import com.wiredog.authenticator.core.Entry
import com.wiredog.authenticator.core.Website
import com.wiredog.authenticator.core.autoFillSites
import com.wiredog.authenticator.services.DeviceAuth
import com.wiredog.authenticator.services.SettingsKey
import com.wiredog.authenticator.services.settings
import com.wiredog.authenticator.ui.components.Banner
import com.wiredog.authenticator.ui.components.BannerKind
import com.wiredog.authenticator.ui.components.CodeCard
import com.wiredog.authenticator.ui.components.Hero
import com.wiredog.authenticator.ui.components.LogoDog
import com.wiredog.authenticator.ui.components.SearchField
import com.wiredog.authenticator.ui.components.SectionHeader
import com.wiredog.authenticator.ui.components.SheetBar
import com.wiredog.authenticator.ui.components.WDButton
import com.wiredog.authenticator.ui.components.everySecond
import com.wiredog.authenticator.ui.components.tap
import com.wiredog.authenticator.ui.screens.safe
import com.wiredog.authenticator.ui.screens.screenBackground
import com.wiredog.authenticator.ui.theme.Icon
import com.wiredog.authenticator.ui.theme.WD
import com.wiredog.authenticator.ui.theme.wdColumn
import kotlinx.coroutines.launch

/**
 * What a suggestion opens. With one code chosen it asks for the unlock if app lock is on and fills, with nothing of its
 * own on screen. Otherwise it shows the code for this site first, then all of them.
 */
class AutofillAuthActivity : FragmentActivity() {
    private var entryId: String? = null
    private var fields: List<AutofillId> = emptyList()
    private var sites: List<String> = emptyList()

    private var entries by mutableStateOf<List<Entry>?>(null)
    private var unreadable by mutableStateOf(false)
    private var asked = false

    private val appLock get() = settings(this).getBoolean(SettingsKey.APP_LOCK, false)

    override fun onCreate(savedInstanceState: Bundle?) {
        if (!settings(this).getBoolean(SettingsKey.ALLOW_SCREENSHOTS, false)) {
            window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
        super.onCreate(savedInstanceState)
        setResult(RESULT_CANCELED)
        entryId = intent.getStringExtra(ENTRY)
        @Suppress("DEPRECATION")
        fields = intent.getParcelableArrayListExtra<AutofillId>(FIELDS).orEmpty()
        sites = intent.getStringArrayListExtra(SITES).orEmpty()
        if (entryId == null) {
            enableEdgeToEdge(SystemBarStyle.dark(0), SystemBarStyle.dark(0))
            setContent { Picker() }
        }
    }

    // The system prompt can only be shown once the screen is up.
    override fun onPostResume() {
        super.onPostResume()
        if (asked) return
        asked = true
        window.decorView.post { unlock() }
    }

    private fun unlock() {
        lifecycleScope.launch {
            val reason = if (entryId != null) "Fill in your code" else "Open your codes"
            if (appLock && !DeviceAuth.ask(this@AutofillAuthActivity, reason)) {
                if (entryId != null) finish()
                return@launch
            }
            val codes = readCodes(this@AutofillAuthActivity)
            val chosen = entryId
            if (chosen != null) {
                val entry = codes?.firstOrNull { it.id == chosen }
                if (entry != null) fill(entry) else finish()
                return@launch
            }
            if (codes == null) unreadable = true else entries = codes
        }
    }

    private fun fill(entry: Entry) {
        val code = entry.code(System.currentTimeMillis())
        if (code != null && fields.isNotEmpty()) {
            val presentation = RemoteViews(packageName, R.layout.autofill_row).apply {
                setTextViewText(R.id.title, entry.title)
                setTextViewText(R.id.subtitle, entry.subtitle)
            }
            val dataset = Dataset.Builder()
            // Some forms have one box for each digit.
            val split = fields.size == code.length
            fields.forEachIndexed { i, field ->
                @Suppress("DEPRECATION")
                dataset.setValue(field, AutofillValue.forText(if (split) code[i].toString() else code), presentation)
            }
            setResult(RESULT_OK, Intent().putExtra(AutofillManager.EXTRA_AUTHENTICATION_RESULT, dataset.build()))
        }
        finish()
    }

    @androidx.compose.runtime.Composable
    private fun Picker() {
        var query by remember { mutableStateOf("") }
        var focused by remember { mutableStateOf(false) }
        val focus = remember { FocusRequester() }
        Box(Modifier.screenBackground().safe(), contentAlignment = Alignment.TopCenter) {
            Column(Modifier.fillMaxSize().wdColumn(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SheetBar("Codes", { finish() })
                val codes = entries
                when {
                    unreadable -> Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                        Hero("Your codes can't be opened", "Open WireDog Auth to fix this.", Icon.WARNING, WD.redText)
                    }
                    codes == null -> {
                        Box(Modifier.weight(1f).fillMaxSize(), contentAlignment = Alignment.Center) { LogoDog(144.dp) }
                        WDButton(
                            "Unlock with ${DeviceAuth.name(this@AutofillAuthActivity)}", Modifier.padding(20.dp),
                            icon = DeviceAuth.icon(this@AutofillAuthActivity),
                        ) { unlock() }
                    }
                    else -> {
                        SearchField(query, { query = it }, focus, focused, { focused = it }, Modifier.padding(horizontal = 16.dp))
                        Codes(codes, query)
                    }
                }
            }
        }
    }

    @androidx.compose.runtime.Composable
    private fun Codes(codes: List<Entry>, query: String) {
        fun matched(entry: Entry) = Website.match(sites, entry.autoFillSites)
        val suggested = if (query.isEmpty()) codes.filter { matched(it) != null } else emptyList()
        // Named after the address that matched, which need not be the first one sent.
        val site = suggested.firstOrNull()?.let(::matched) ?: sites.firstOrNull()
        val rest = codes.filter { entry ->
            suggested.none { it.id == entry.id } &&
                (query.isEmpty() || entry.issuer.contains(query, true) || entry.account.contains(query, true))
        }
        val hidden = settings(this).getBoolean(SettingsKey.HIDE_CODES, false)

        @androidx.compose.runtime.Composable
        fun card(entry: Entry) {
            Box(Modifier.padding(horizontal = 16.dp).tap { fill(entry) }) {
                CodeCard(entry, everySecond(), hidden = hidden, onNewCode = {}, onCopy = { fill(entry) })
            }
        }

        LazyColumn(contentPadding = PaddingValues(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (site != null && suggested.isNotEmpty()) {
                item { SectionHeader("Suggested for $site") }
                items(suggested, key = { it.id }) { card(it) }
            } else if (site != null && query.isEmpty()) {
                item { Banner(BannerKind.INFO, "No code matches $site. Only use a code if you trust this site.", 16.dp) }
            }
            if (rest.isNotEmpty()) {
                item { SectionHeader("All codes") }
                items(rest, key = { it.id }) { card(it) }
            }
        }
    }

    companion object {
        const val ENTRY = "entry"
        const val FIELDS = "fields"
        const val SITES = "sites"
    }
}
