package com.selfcontrolk.app.data

import android.content.Context
import androidx.core.content.edit

class KeyboardPreferences(context: Context) {
    private val preferences = context.getSharedPreferences("self_control_k", Context.MODE_PRIVATE)

    var isActivated: Boolean
        get() = preferences.getBoolean(KEY_ACTIVATED, false)
        set(value) = preferences.edit { putBoolean(KEY_ACTIVATED, value) }

    var onboardingAccepted: Boolean
        get() = preferences.getBoolean(KEY_ONBOARDING_ACCEPTED, false)
        set(value) = preferences.edit { putBoolean(KEY_ONBOARDING_ACCEPTED, value) }

    var setupComplete: Boolean
        get() = preferences.getBoolean(KEY_SETUP_COMPLETE, false)
        set(value) = preferences.edit { putBoolean(KEY_SETUP_COMPLETE, value) }

    var theme: Theme
        get() = Theme.entries.firstOrNull { it.name == preferences.getString(KEY_THEME, null) } ?: Theme.CHARCOAL
        set(value) = preferences.edit { putString(KEY_THEME, value.name) }

    var height: Height
        get() = Height.entries.firstOrNull { it.name == preferences.getString(KEY_HEIGHT, null) } ?: Height.STANDARD
        set(value) = preferences.edit { putString(KEY_HEIGHT, value.name) }

    var bankingPackages: Set<String>
        get() = preferences.getStringSet(KEY_BANKING_PACKAGES, emptySet())?.toSet() ?: emptySet()
        set(value) = preferences.edit { putStringSet(KEY_BANKING_PACKAGES, value.toSet()) }

    var focusWords: Set<String>
        get() = preferences.getStringSet(KEY_FOCUS_WORDS, emptySet())?.toSet() ?: emptySet()
        set(value) = preferences.edit { putStringSet(KEY_FOCUS_WORDS, value.toSet()) }

    var usedReferences: Set<String>
        get() = preferences.getStringSet(KEY_USED_REFERENCES, emptySet())?.toSet() ?: emptySet()
        set(value) = preferences.edit { putStringSet(KEY_USED_REFERENCES, value.toSet()) }

    var temporaryAccessUntilMillis: Long
        get() = preferences.getLong(KEY_TEMPORARY_ACCESS_UNTIL, 0L)
        private set(value) = preferences.edit { putLong(KEY_TEMPORARY_ACCESS_UNTIL, value) }

    fun grantInitialTemporaryAccess(nowMillis: Long = System.currentTimeMillis()) {
        if (!isActivated && temporaryAccessUntilMillis <= nowMillis) {
            temporaryAccessUntilMillis = nowMillis + TEMPORARY_ACCESS_DURATION_MILLIS
        }
    }

    fun addTemporaryAccess(nowMillis: Long = System.currentTimeMillis()) {
        if (!isActivated) {
            temporaryAccessUntilMillis =
                maxOf(temporaryAccessUntilMillis, nowMillis) + TEMPORARY_ACCESS_DURATION_MILLIS
        }
    }

    fun hasKeyboardAccess(nowMillis: Long = System.currentTimeMillis()): Boolean =
        isActivated || temporaryAccessUntilMillis > nowMillis

    fun temporaryAccessRemainingMillis(nowMillis: Long = System.currentTimeMillis()): Long =
        (temporaryAccessUntilMillis - nowMillis).coerceAtLeast(0L)

    fun markActivated(reference: String) {
        preferences.edit {
            putBoolean(KEY_ACTIVATED, true)
            putStringSet(KEY_USED_REFERENCES, usedReferences + reference.uppercase())
        }
    }

    fun resetSettings() {
        preferences.edit {
            remove(KEY_THEME)
            remove(KEY_HEIGHT)
            remove(KEY_BANKING_PACKAGES)
            remove(KEY_FOCUS_WORDS)
        }
    }

    enum class Theme(val label: String, val background: Int, val key: Int, val accent: Int) {
        PURE_BLACK("Pure Black", 0xFF000000.toInt(), 0xFF141414.toInt(), 0xFF1D7AFC.toInt()),
        CHARCOAL("Charcoal Dark", 0xFF121212.toInt(), 0xFF1F1F1F.toInt(), 0xFF2979FF.toInt()),
        MIDNIGHT("Midnight Blue", 0xFF0B192C.toInt(), 0xFF13263F.toInt(), 0xFF3B82F6.toInt()),
        OBSIDIAN("Obsidian Slate", 0xFF18181B.toInt(), 0xFF27272A.toInt(), 0xFF38BDF8.toInt())
    }

    enum class Height(val label: String, val scale: Float) {
        COMPACT("Small", 0.85f),
        STANDARD("Standard", 1f),
        TALL("Large", 1.15f)
    }

    private companion object {
        const val KEY_ACTIVATED = "activated"
        const val KEY_ONBOARDING_ACCEPTED = "onboarding_accepted"
        const val KEY_SETUP_COMPLETE = "setup_complete"
        const val KEY_THEME = "theme"
        const val KEY_HEIGHT = "height"
        const val KEY_BANKING_PACKAGES = "banking_packages"
        const val KEY_FOCUS_WORDS = "focus_words"
        const val KEY_USED_REFERENCES = "used_references"
        const val KEY_TEMPORARY_ACCESS_UNTIL = "temporary_access_until"
        const val TEMPORARY_ACCESS_DURATION_MILLIS = 4 * 60 * 1000L
    }
}
