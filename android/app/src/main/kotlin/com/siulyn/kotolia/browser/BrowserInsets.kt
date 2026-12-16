package com.siulyn.kotolia.browser

import android.webkit.WebView

/** Extend the document's scroll range without shrinking the viewport or adding a native strip. */
internal fun WebView.updateToolbarInset(heightPx: Int) {
    if (heightPx <= 0) return
    evaluateJavascript(
        """
        (() => {
          const root = document.documentElement;
          if (!root || !document.body || document.fullscreenElement) return;
          const scale = devicePixelRatio * (window.visualViewport?.scale || 1);
          const inset = Math.ceil($heightPx / scale);
          let sheet = window.__kotoliaToolbar;
          if (!sheet) {
            sheet = new CSSStyleSheet();
            sheet.base = parseFloat(getComputedStyle(root).paddingBottom) || 0;
            document.adoptedStyleSheets = [...document.adoptedStyleSheets, sheet];
            window.__kotoliaToolbar = sheet;
          }
          sheet.replaceSync(':root:not(:fullscreen) { padding-bottom: ' + (sheet.base + inset) + 'px !important; }');
        })()
        """.trimIndent(), null,
    )
}
