package com.selfcontrolk.app.guard

import android.text.InputType
import android.view.inputmethod.EditorInfo
import com.selfcontrolk.app.data.KeyboardPreferences

object BankingBypassPolicy {
    private val bankingPackages = setOf(
        "com.combanketh.mobilebanking",
        "cn.com.weimob.telebirr",
        "eth.et.telebirr",
        "com.bankofabyssinia",
        "com.dashenbank.dashensuperapp",
        "com.awashbank.mobile"
    )

    fun shouldBypass(info: EditorInfo?, userPackages: Set<String>): Boolean {
        if (info == null) return false
        val variation = info.inputType and InputType.TYPE_MASK_VARIATION
        val passwordVariations = setOf(
            InputType.TYPE_TEXT_VARIATION_PASSWORD,
            InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD,
            InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD,
            InputType.TYPE_NUMBER_VARIATION_PASSWORD
        )
        return variation in passwordVariations ||
            info.packageName in bankingPackages ||
            info.packageName in userPackages
    }

    fun userPackages(preferences: KeyboardPreferences): Set<String> = preferences.bankingPackages
}
