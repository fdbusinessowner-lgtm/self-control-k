package com.selfcontrolk.app.guard

import java.text.Normalizer
import java.util.Locale

class KeywordGuardEngine {
    data class Match(val start: Int, val end: Int, val word: String) {
        val length: Int get() = end - start
    }

    fun findSuffixMatch(text: CharSequence, words: Set<String>): Match? {
        if (words.isEmpty()) return null
        val lastToken = Regex("[\\p{L}\\p{M}\\p{N}_]+").findAll(text).lastOrNull() ?: return null
        if (text.subSequence(lastToken.range.last + 1, text.length).any {
                it.isLetterOrDigit() || it == '_' || it.code >= 0x80
            }
        ) return null
        val value = lastToken.value
        return value.takeIf { candidate ->
            words.any { it.normalized() == candidate.normalized() }
        }?.let { Match(lastToken.range.first, lastToken.range.last + 1, value) }
    }

    fun containsRestrictedWord(text: CharSequence, words: Set<String>): Boolean {
        return firstMatch(text, words) != null
    }

    fun firstMatch(text: CharSequence, words: Set<String>): Match? {
        if (words.isEmpty()) return null
        val normalizedWords = words.associateBy { it.normalized() }
        return Regex("[\\p{L}\\p{M}\\p{N}_]+").findAll(text).firstNotNullOfOrNull { token ->
            normalizedWords[token.value.normalized()]?.let {
                Match(token.range.first, token.range.last + 1, token.value)
            }
        }
    }

    private fun String.normalized(): String =
        Normalizer.normalize(this, Normalizer.Form.NFC).lowercase(Locale.ROOT)
}
