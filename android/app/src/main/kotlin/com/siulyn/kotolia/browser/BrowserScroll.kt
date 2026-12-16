package com.siulyn.kotolia.browser

/** Only observed WebView movement following a drag can collapse the toolbar. */
internal class BrowserScroll(private val density: Float) {
    var compact = false
        private set
    private var tracking = false
    private var distance = 0

    fun beginDrag() {
        if (tracking) return
        tracking = true
        distance = 0
    }

    fun endDrag() {
        tracking = false
        distance = 0
    }

    fun expand() {
        endDrag()
        compact = false
    }

    fun moved(y: Int, oldY: Int): Boolean {
        val delta = y - oldY
        if (y <= 12 * density) {
            compact = false
            distance = 0
        } else if (delta != 0) {
            if (delta > 0 && distance < 0 || delta < 0 && distance > 0) distance = 0
            distance += delta
            if (distance <= -6 * density) compact = false
            if (tracking && y > 64 * density && distance >= 22 * density) compact = true
        }
        return compact
    }
}
