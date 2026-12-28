package com.wiredog.authenticator.services

import android.content.Context
import android.content.SharedPreferences

/** Settings the app and AutoFill share. */
object SettingsKey {
    const val ONBOARDED = "onboarded"
    const val APP_LOCK = "appLock"
    const val LOCK_DELAY = "lockDelay"
    const val HIDE_CODES = "hideCodes"
    const val HIDE_IN_SWITCHER = "hideInSwitcher"
    const val ALLOW_SCREENSHOTS = "allowScreenshots"
    const val NOTICE_HIDDEN_UNTIL = "noticeHiddenUntil"
    const val AUTOFILL_OFFER_DUE = "autoFillOfferDue"
    const val AUTOFILL_OFFERED = "autoFillOffered"
    /** Set before anything is erased and cleared last, so an interrupted erase is finished at the next launch. */
    const val ERASING = "erasing"
}

fun settings(context: Context, name: String = "settings"): SharedPreferences =
    context.getSharedPreferences(name, Context.MODE_PRIVATE)
