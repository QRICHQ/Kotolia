package com.siulyn.kotolia.diagnostics

import android.content.Context
import android.os.Build
import androidx.core.content.pm.PackageInfoCompat
import com.siulyn.kotolia.AudioCore
import com.siulyn.kotolia.core.obj
import java.util.concurrent.Executors
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.withContext
import org.json.JSONObject

/** Serialize platform events off the UI thread. The native writer also serializes core events. */
internal object Diagnostics {
    private val queue = Executors.newSingleThreadExecutor { Thread(it, "KotoliaDiagnostics") }
    private val dispatcher = queue.asCoroutineDispatcher()
    @Volatile private var cache: String? = null

    @Synchronized
    fun start(context: Context) {
        if (cache != null) return
        runCatching {
            val path = context.cacheDir.path
            val info = context.packageManager.getPackageInfo(context.packageName, 0)
            AudioCore.call(path, obj(
                "op" to "diagnosticStart", "platform" to "android",
                "build" to PackageInfoCompat.getLongVersionCode(info), "os" to Build.VERSION.SDK_INT,
            ).toString().toByteArray())
            cache = path
        }
    }

    fun foreground(context: Context) {
        queue.execute { start(context) }
        event("app.foreground")
    }

    fun event(name: String, code: Int = 0) {
        queue.execute {
            val path = cache ?: return@execute
            runCatching {
                val data = obj("op" to "diagnosticEvent", "event" to name, "code" to code)
                AudioCore.call(path, data.toString().toByteArray())
            }
        }
    }

    suspend fun snapshot(context: Context): String = withContext(dispatcher) {
        start(context)
        val reply = AudioCore.call(checkNotNull(cache), obj("op" to "diagnosticExport").toString().toByteArray())
        val logs = JSONObject(reply.decodeToString()).getString("text")
        val version = context.packageManager.getPackageInfo(context.packageName, 0).versionName
        "Kotolia $version | Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})" +
            " | ${Build.MANUFACTURER} ${Build.MODEL} | ${Build.SUPPORTED_ABIS.firstOrNull()} | UTC\n\n$logs"
    }
}
