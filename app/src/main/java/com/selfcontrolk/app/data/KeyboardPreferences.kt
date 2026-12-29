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

    var setupContinued: Boolean
        get() = preferences.getBoolean(KEY_SETUP_CONTINUED, false)
        set(value) = preferences.edit { putBoolean(KEY_SETUP_CONTINUED, value) }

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

    enum class Theme(val background: Int, val key: Int, val accent: Int) {
        PURE_BLACK(0xFF000000.toInt(), 0xFF141414.toInt(), 0xFF1D7AFC.toInt()),
        CHARCOAL(0xFF121212.toInt(), 0xFF1F1F1F.toInt(), 0xFF2979FF.toInt()),
        MIDNIGHT(0xFF0B192C.toInt(), 0xFF13263F.toInt(), 0xFF3B82F6.toInt()),
        OBSIDIAN(0xFF18181B.toInt(), 0xFF27272A.toInt(), 0xFF38BDF8.toInt())
    }

    enum class Height(val scale: Float) {
        COMPACT(0.85f),
        STANDARD(1f),
        TALL(1.15f)
    }

    private companion object {
        const val KEY_ACTIVATED = "activated"
        const val KEY_ONBOARDING_ACCEPTED = "onboarding_accepted"
        const val KEY_SETUP_CONTINUED = "setup_continued"
        const val KEY_THEME = "theme"
        const val KEY_HEIGHT = "height"
        const val KEY_BANKING_PACKAGES = "banking_packages"
        const val KEY_FOCUS_WORDS = "focus_words"
        const val KEY_USED_REFERENCES = "used_references"
    }
}
