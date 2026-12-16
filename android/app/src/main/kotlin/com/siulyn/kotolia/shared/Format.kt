package com.siulyn.kotolia.shared

internal fun clock(ms: Long): String =
    (ms.coerceAtLeast(0) / 1000).let {
        if (it >= 3600) "%d:%02d:%02d".format(it / 3600, it / 60 % 60, it % 60)
        else "%02d:%02d".format(it / 60, it % 60)
    }
