package com.siulyn.kotolia.subtitles

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.siulyn.kotolia.R
import com.siulyn.kotolia.app.LibraryStore
import com.siulyn.kotolia.core.RowData
import com.siulyn.kotolia.core.list
import com.siulyn.kotolia.core.s
import com.siulyn.kotolia.shared.Confirm
import com.siulyn.kotolia.shared.SoftAlert

@Composable
internal fun versionName(store: LibraryStore, version: RowData, number: Int): String {
    val name = version.s("name")
    val label = when {
        name == "Video subtitles" -> stringResource(R.string.video_track)
        version.has("watch") && name !in setOf("Edited manually", "Imported subtitles") ->
            stringResource(R.string.local_asr) + " · " + store.coreLabel(name)
        else -> store.coreLabel(name)
    }
    val provider = when {
        version.optInt("cloud") == 1 -> stringResource(R.string.cloud_translation)
        version.optInt("cpuFallback") == 1 -> stringResource(R.string.fallback_suffix).trimStart(' ', '·')
        version.s("requestedBackend") == "vulkan" -> "Vulkan GPU"
        version.s("requestedBackend") == "opencl" -> "Adreno GPU"
        version.s("requestedBackend") == "hexagon" -> "Hexagon NPU"
        version.s("requestedBackend") == "cpu" && version.s("name") != "Edited manually" -> "CPU"
        else -> ""
    }
    val context = if (version.optInt("contextLines") > 0)
        stringResource(R.string.context_suffix, version.optInt("contextLines")) else ""
    val prompt = if (version.optInt("customPrompt") == 1) stringResource(R.string.prompt_suffix) else ""
    return listOf(number.toString(), label, version.s("target_lang"), provider)
        .filter { it.isNotEmpty() }.joinToString(" · ") + context + prompt
}

@Composable
internal fun VersionDialog(store: LibraryStore, close: () -> Unit) {
    val view = store.studio
    var removing by remember { mutableStateOf("") }
    if (removing.isNotEmpty()) {
        val translated = removing == "translation"
        Confirm(
            stringResource(if (translated) R.string.confirm_delete_translation else R.string.confirm_delete_version),
            stringResource(R.string.other_versions_will_be_kept), stringResource(R.string.delete), close,
        ) { store.studioAction(if (translated) "deleteTranslation" else "deleteRun") }
        return
    }
    SoftAlert(
        onDismissRequest = close,
        title = { Text(stringResource(R.string.switch_version)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                for (key in listOf("runs", "versions")) {
                    val versions = view.list(key)
                    if (versions.isEmpty()) continue
                    val original = key == "runs"
                    Text(stringResource(if (original) R.string.original else R.string.translation))
                    versions.forEachIndexed { index, version ->
                        val selected = version.s("id") == view.s(if (original) "run" else "translation")
                        TextButton({
                            if (original) store.studioAction("studio", "run" to version.s("id"))
                            else store.studioAction("studio", "run" to view.s("run"), "translation" to version.s("id"))
                            close()
                        }) {
                            Text((if (selected) "✓  " else "") + versionName(store, version, versions.size - index))
                        }
                    }
                }
                HorizontalDivider()
                if (view.s("translation").isNotEmpty()) TextButton({ removing = "translation" }) {
                    Text(stringResource(R.string.delete_current_translation), color = MaterialTheme.colorScheme.error)
                }
                TextButton({ removing = "run" }) {
                    Text(stringResource(R.string.delete_subtitle_version), color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = { TextButton(close) { Text(stringResource(R.string.close)) } },
    )
}
