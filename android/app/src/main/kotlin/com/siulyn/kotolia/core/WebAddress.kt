package com.siulyn.kotolia.core

import android.net.Uri

internal fun address(text: String, invalid: () -> String): String {
    val input = text.trim()
    val url = if (input.contains("://")) input else "https://$input"
    val uri = Uri.parse(url)
    checkForUser(
        uri.scheme in listOf("https", "http") && !uri.host.isNullOrBlank() && uri.userInfo == null
    ) {
        invalid()
    }
    return url
}
