package com.wiredog.authenticator.autofill

import android.app.PendingIntent
import android.app.assist.AssistStructure
import android.app.slice.Slice
import android.content.Intent
import android.os.Build
import android.os.CancellationSignal
import android.service.autofill.AutofillService
import android.service.autofill.Dataset
import android.service.autofill.FillCallback
import android.service.autofill.FillRequest
import android.service.autofill.FillResponse
import android.service.autofill.InlinePresentation
import android.service.autofill.SaveCallback
import android.service.autofill.SaveRequest
import android.text.InputType
import android.view.View
import android.view.autofill.AutofillId
import android.widget.RemoteViews
import androidx.autofill.inline.v1.InlineSuggestionUi
import com.wiredog.authenticator.R
import com.wiredog.authenticator.app.MainActivity
import com.wiredog.authenticator.core.Entry
import com.wiredog.authenticator.core.Merge
import com.wiredog.authenticator.core.OtpKind
import com.wiredog.authenticator.core.VaultStore
import com.wiredog.authenticator.core.Website
import com.wiredog.authenticator.core.autoFillSites

/**
 * Offers codes above the keyboard. It only reads the list, and nothing is filled until the person picks it. Codes are
 * made at that moment, by the activity each suggestion opens.
 */
class CodeAutofillService : AutofillService() {
    override fun onFillRequest(request: FillRequest, cancellationSignal: CancellationSignal, callback: FillCallback) {
        val structure = request.fillContexts.lastOrNull()?.structure
        val form = structure?.let(::OtpForm)
        if (form == null || form.fields.isEmpty() || structure.activityComponent.packageName == packageName) {
            return callback.onSuccess(null)
        }
        val entries = readCodes(this) ?: return callback.onSuccess(null)
        if (entries.isEmpty()) return callback.onSuccess(null)

        val sites = form.sites
        val suggested = entries.filter { Website.match(sites, it.autoFillSites) != null }.take(MOST_SUGGESTIONS)
        val inline = if (Build.VERSION.SDK_INT >= 30) request.inlineSuggestionsRequest else null
        val specs = inline?.inlinePresentationSpecs.orEmpty()
        val slots = inline?.maxSuggestionCount ?: 0

        val response = FillResponse.Builder()
        val rows: List<Entry?> = suggested + null
        // Room for "All codes" is always kept.
        rows.forEachIndexed { index, entry ->
            val title = entry?.title ?: "All codes"
            val subtitle = entry?.subtitle ?: "WireDog Auth"
            val presentation = RemoteViews(packageName, R.layout.autofill_row).apply {
                setTextViewText(R.id.title, title)
                setTextViewText(R.id.subtitle, subtitle)
                setViewVisibility(R.id.subtitle, if (subtitle.isEmpty()) View.GONE else View.VISIBLE)
            }
            val intent = Intent(this, AutofillAuthActivity::class.java)
                .putExtra(AutofillAuthActivity.ENTRY, entry?.id)
                .putExtra(AutofillAuthActivity.FIELDS, ArrayList(form.fields))
                .putExtra(AutofillAuthActivity.SITES, ArrayList(sites))
                // Makes each pending intent its own.
                .setAction("fill:${entry?.id}:${form.fields.first()}")
            val pending = PendingIntent.getActivity(
                this, index, intent, PendingIntent.FLAG_CANCEL_CURRENT or mutableFlag(),
            )
            val spec = specs.getOrNull(minOf(index, specs.size - 1))
            val chip = if (Build.VERSION.SDK_INT >= 30 && spec != null && index < slots) {
                InlinePresentation(slice(title, subtitle), spec, false)
            } else null
            val dataset = Dataset.Builder()
            form.fields.forEach { field ->
                @Suppress("DEPRECATION")
                if (Build.VERSION.SDK_INT >= 30 && chip != null) dataset.setValue(field, null, presentation, chip)
                else dataset.setValue(field, null, presentation)
            }
            dataset.setAuthentication(pending.intentSender)
            response.addDataset(dataset.build())
        }
        callback.onSuccess(response.build())
    }

    /** Codes are never saved from here. */
    override fun onSaveRequest(request: SaveRequest, callback: SaveCallback) = callback.onSuccess()

    @androidx.annotation.RequiresApi(30)
    private fun slice(title: String, subtitle: String): Slice {
        val attribution = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE,
        )
        val content = InlineSuggestionUi.newContentBuilder(attribution).setTitle(title)
        if (subtitle.isNotEmpty()) content.setSubtitle(subtitle)
        return content.build().slice
    }

    private fun mutableFlag() = if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0

    companion object {
        private const val MOST_SUGGESTIONS = 3
    }
}

/** The codes AutoFill can use. Null if the list can't be opened. */
fun readCodes(context: android.content.Context): List<Entry>? {
    val prefs = com.wiredog.authenticator.services.settings(context)
    if (prefs.getBoolean(com.wiredog.authenticator.services.SettingsKey.ERASING, false)) return null
    return try {
        val store = VaultStore(
            com.wiredog.authenticator.app.vaultDirectory(context),
            com.wiredog.authenticator.services.AndroidKeyStore(context),
        )
        store.load()
        store.records.filter { it.isLive && it.otpKind == OtpKind.TOTP && it.isUsable }.sortedWith(Merge.order)
    } catch (_: Exception) {
        null
    }
}

/** The one-time code boxes on a screen, and the website it shows if a browser says so. */
private class OtpForm(structure: AssistStructure) {
    val fields = mutableListOf<AutofillId>()
    val sites = mutableListOf<String>()

    init {
        // Any app can claim to show any website, so only a browser's word is taken.
        val isBrowser = structure.activityComponent.packageName in BROWSERS
        for (i in 0 until structure.windowNodeCount) {
            walk(structure.getWindowNodeAt(i).rootViewNode, null, isBrowser)
        }
    }

    private fun walk(node: AssistStructure.ViewNode, inherited: String?, isBrowser: Boolean) {
        val domain = node.webDomain?.takeIf { it.isNotEmpty() } ?: inherited
        val id = node.autofillId
        if (id != null && node.autofillType == View.AUTOFILL_TYPE_TEXT && isOtp(node)) {
            fields.add(id)
            if (isBrowser && domain != null && domain !in sites) sites.add(domain)
        }
        for (i in 0 until node.childCount) walk(node.getChildAt(i), domain, isBrowser)
    }

    private fun isOtp(node: AssistStructure.ViewNode): Boolean {
        val hints = node.autofillHints.orEmpty().map { it.lowercase() }
        if (hints.any { "otp" in it || "one-time" in it || "onetime" in it }) return true
        val attributes = node.htmlInfo?.attributes.orEmpty().associate { it.first.lowercase() to it.second.lowercase() }
        if (attributes["autocomplete"]?.contains("one-time-code") == true) return true
        val words = listOfNotNull(
            node.hint, node.idEntry, attributes["name"], attributes["id"], attributes["aria-label"], attributes["placeholder"],
        ).joinToString(" ").lowercase()
        if (words.isEmpty() || NOT_OTP.containsMatchIn(words)) return false
        if (OTP.containsMatchIn(words)) return true
        // A plain "code" box counts only where numbers are typed.
        val numeric = node.inputType and InputType.TYPE_MASK_CLASS == InputType.TYPE_CLASS_NUMBER ||
            attributes["inputmode"] == "numeric"
        return numeric && PLAIN_CODE.containsMatchIn(words)
    }

    private companion object {
        val OTP = Regex("otp|one.?time|totp|2fa|mfa|two.?factor|two.?step|verification.?code|authenticator|auth.?code")
        val PLAIN_CODE = Regex("code")
        val NOT_OTP = Regex("cvv|cvc|card|zip|postal|promo|coupon|country|area.?code|gift")
        val BROWSERS = setOf(
            "com.android.chrome", "com.chrome.beta", "com.chrome.dev", "com.chrome.canary", "org.chromium.chrome",
            "org.mozilla.firefox", "org.mozilla.firefox_beta", "org.mozilla.fenix", "org.mozilla.focus",
            "com.microsoft.emmx", "com.brave.browser", "com.opera.browser", "com.sec.android.app.sbrowser",
            "com.vivaldi.browser", "com.duckduckgo.mobile.android", "org.torproject.torbrowser",
        )
    }
}
