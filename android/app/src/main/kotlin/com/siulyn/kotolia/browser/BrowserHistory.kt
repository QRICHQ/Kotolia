package com.siulyn.kotolia.browser

import android.os.Bundle
import android.webkit.WebView

/**
 * Transient per-tab history for tab switches, activity recreation and player returns. Never persisted in
 * savedInstanceState, sent over Binder or written to disk by the app.
 */
internal class BrowserHistory {
    private var history: Bundle? = null
    private var entry: String? = null
    private var offset = 0

    fun capture(page: String, web: WebView) {
        entry = page
        offset = web.scrollY
        history = Bundle().takeIf { web.saveState(it) != null }
    }

    fun restore(page: String, web: WebView): Int {
        val state = history?.takeIf { page == entry }
        history = null
        entry = null
        if (state != null && web.restoreState(state) != null) return offset
        web.loadUrl(page)
        return 0
    }
}
