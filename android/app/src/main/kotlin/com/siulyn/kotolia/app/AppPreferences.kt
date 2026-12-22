package com.siulyn.kotolia.app

import android.content.SharedPreferences
import androidx.core.content.edit
import com.siulyn.kotolia.shared.parsePlaybackSpeed

/** Read the existing options file at the point of use. Never derive speech settings from the UI locale. */
internal class AppPreferences(private val prefs: SharedPreferences) {
    val language get() = prefs.getString("language", null) ?: "auto"
    val target get() = prefs.getString("target", null) ?: "zh-CN"
    val autoTranslate get() = prefs.getBoolean("autoTranslate", true)
    val translateOnOpen get() = autoTranslate && prefs.getString("subtitleMode", "bilingual") != "original"
    val contextLines get() = prefs.getString("contextLines", null)?.toIntOrNull()?.coerceIn(0, 20) ?: 10
    val style get() = when (val saved = prefs.getString("style", null)) {
        "compact", "literal" -> saved
        else -> "natural"
    }
    val holdSpeed get() = prefs.getString("holdSpeed", null)?.let(::parsePlaybackSpeed) ?: 3f

    fun prompt(fallback: String): String {
        if (!prefs.getBoolean("promptEnabled", false)) return ""
        return (prefs.getString("translationPrompt", null) ?: fallback).trim()
    }

    // Only installations predating the stable names have localized values.
    fun appearance(legacyDark: String, legacyLight: String): String {
        val saved = prefs.getString("theme", "system")
        val value = when (saved) {
            legacyDark -> "dark"
            legacyLight -> "light"
            "dark", "light" -> saved
            else -> "system"
        }
        if (value != saved) prefs.edit { putString("theme", value) }
        return value
    }
}
