package com.siulyn.kotolia.core

internal const val codePrefix = "webAdapter."
internal const val enabledPrefix = "webEnabled."
internal fun adapterFor(prefs: android.content.SharedPreferences, host: String): String =
    if (prefs.getBoolean(enabledPrefix + host, false)) prefs.getString(codePrefix + host, "").orEmpty() else ""
