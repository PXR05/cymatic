package com.pxr.cymatic.data.model

import java.util.Locale

enum class CjkFontVariant(val label: String) {
    JAPANESE("Japanese"),
    KOREAN("Korean"),
    SIMPLIFIED_CHINESE("Simplified Chinese");

    companion object {
        fun fromLanguageTag(tag: String?): CjkFontVariant? {
            if (tag.isNullOrBlank()) return null
            val locale = Locale.forLanguageTag(tag.trim().replace('_', '-'))
            return when (locale.language) {
                "ja", "jpn" -> JAPANESE
                "ko", "kor" -> KOREAN
                "zh", "zho", "chi", "cmn", "yue" -> SIMPLIFIED_CHINESE
                else -> null
            }
        }

        internal fun fromPreference(value: String?): CjkFontVariant? = when (value) {
            "LATIN", "TRADITIONAL_CHINESE", "HONG_KONG", "TAIWAN" -> SIMPLIFIED_CHINESE
            else -> entries.firstOrNull { it.name == value }
        }

        fun fromText(text: String): CjkFontVariant? {
            var variant: CjkFontVariant? = null
            var offset = 0
            while (offset < text.length) {
                val codePoint = text.codePointAt(offset)
                val signal = when (Character.UnicodeScript.of(codePoint)) {
                    Character.UnicodeScript.HIRAGANA, Character.UnicodeScript.KATAKANA -> JAPANESE
                    Character.UnicodeScript.HANGUL -> KOREAN
                    else -> null
                }
                if (signal != null) {
                    if (variant != null && variant != signal) return null
                    variant = signal
                }
                offset += Character.charCount(codePoint)
            }
            return variant
        }
    }
}
