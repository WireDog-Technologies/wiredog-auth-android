package com.wiredog.authenticator.services

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PersistableBundle
import android.os.SystemClock

object Clipboard {
    private const val LABEL = "WireDog Auth"
    private val handler = Handler(Looper.getMainLooper())

    /** Marked as sensitive, so Android hides it in previews, and cleared after `seconds`. */
    fun copy(context: Context, text: String, seconds: Int = 60) {
        val app = context.applicationContext
        val clip = ClipData.newPlainText(LABEL, text)
        clip.description.extras = PersistableBundle().apply {
            val key = if (Build.VERSION.SDK_INT >= 33) ClipDescription.EXTRA_IS_SENSITIVE else "android.content.extra.IS_SENSITIVE"
            putBoolean(key, true)
        }
        manager(app).setPrimaryClip(clip)
        handler.removeCallbacksAndMessages(null)
        handler.postDelayed({ clear(app) }, seconds * 1000L)
        // The timer above sleeps when Android freezes the app, so an alarm backs it up.
        app.getSystemService(AlarmManager::class.java)
            .set(AlarmManager.ELAPSED_REALTIME, SystemClock.elapsedRealtime() + seconds * 1000L, pending(app))
    }

    /** Text from the clipboard, for the Paste button. */
    fun read(context: Context): ClipData.Item? = manager(context).primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)

    fun clear(context: Context) {
        val manager = manager(context)
        // In the background Android hides the clipboard, and then it is cleared without looking.
        val label = manager.primaryClipDescription?.label
        if (label != null && label != LABEL) return
        if (Build.VERSION.SDK_INT >= 28) manager.clearPrimaryClip() else manager.setPrimaryClip(ClipData.newPlainText("", ""))
    }

    private fun manager(context: Context) = context.getSystemService(ClipboardManager::class.java)

    private fun pending(context: Context) = PendingIntent.getBroadcast(
        context, 0, Intent(context, ClipboardClear::class.java),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )
}

class ClipboardClear : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) = Clipboard.clear(context)
}
