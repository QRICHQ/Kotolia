package com.siulyn.kotolia.models

import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit

/** A pack can resume only against its original catalog selection. */
internal class ModelManager(initial: PackDownload?) {
    var download by mutableStateOf(initial)
        private set

    fun begin(id: String, remaining: Long): Long {
        val previous = download?.takeIf { it.id == id }
        val total = maxOf(remaining, previous?.total ?: 0L)
        val base = total - remaining
        download = PackDownload(id, total, maxOf(base, previous?.bytes ?: 0L))
        return base
    }

    fun verifying(value: Boolean) {
        download = download?.copy(verifying = value)
    }

    fun received(bytes: Long) {
        val current = download ?: return
        if (!current.paused && !current.verifying) download = current.copy(bytes = bytes)
    }

    fun pause(): PackDownload? {
        download = download?.copy(paused = true, verifying = false)
        return download
    }

    fun clear() {
        download = null
    }
}

internal fun SharedPreferences.pausedModelPack(): PackDownload? =
    getString("pausedPack", null)?.let {
        PackDownload(it, getLong("packTotal", 0), getLong("packBytes", 0), paused = true)
    }

internal fun SharedPreferences.saveModelCheckpoint(pending: PackDownload) = edit {
    putString("pausedPack", pending.id)
    putLong("packTotal", pending.total)
    putLong("packBytes", pending.bytes)
}
