package com.siulyn.kotolia.downloads

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.siulyn.kotolia.R
import com.siulyn.kotolia.app.LibraryStore
import com.siulyn.kotolia.core.RowData
import com.siulyn.kotolia.core.list
import com.siulyn.kotolia.core.s
import com.siulyn.kotolia.library.VideoCover
import com.siulyn.kotolia.library.VideoMenu
import com.siulyn.kotolia.library.displayTitle
import com.siulyn.kotolia.library.isEpisode
import com.siulyn.kotolia.shared.Confirm
import com.siulyn.kotolia.shared.Group
import com.siulyn.kotolia.shared.sizeText
import java.io.File
import java.util.UUID

private fun amount(bytes: Long) = when {
    bytes >= 1_000_000 -> sizeText(bytes)
    bytes >= 1000 -> "%.1f KB".format(bytes / 1000.0)
    else -> "$bytes B"
}

@Composable
internal fun Downloads(store: LibraryStore) {
    val tasks = store.state.list("tasks")
    val finished = store.media.filter { it.s("kind") == "downloaded" }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Group {
                Column(Modifier.padding(horizontal = 14.dp)) {
                    DownloadLimit(R.string.video_limit, store.videoLimit, 3) {
                        store.videoLimit = it
                        store.prefs.edit().putInt("videoLimit", it).apply()
                    }
                    DownloadLimit(R.string.segment_limit, store.segmentLimit, 6) {
                        store.segmentLimit = it
                        store.prefs.edit().putInt("segmentLimit", it).apply()
                    }
                }
            }
        }
        if (tasks.isEmpty() && finished.isEmpty()) item {
            Text(stringResource(R.string.no_downloads),
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        items(tasks, key = { it.s("id") }) { DownloadRow(store, it) }
        if (finished.isNotEmpty()) item {
            Text(stringResource(R.string.downloaded_prefix) + finished.size, Modifier.padding(top = 6.dp), style = MaterialTheme.typography.titleMedium)
        }
        items(finished, key = { it.s("id") }) { video ->
            Group {
                Row(Modifier.fillMaxWidth().clickable { store.select(video) }.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    VideoCover(store, video)
                    Column(Modifier.weight(1f)) {
                        Text(video.s("title"), maxLines = 2, overflow = TextOverflow.Ellipsis)
                        if (video.isEpisode) Text(video.displayTitle + " · " +
                            stringResource(R.string.library_episode, video.optInt("episode")), maxLines = 1,
                            overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    VideoMenu(store, video)
                }
            }
        }
    }
}

@Composable
private fun DownloadRow(store: LibraryStore, task: RowData) {
    val key = task.s("id")
    val active = store.transfers.find { it.key == key }
    val bytes = active?.bytes ?: task.optLong("downloaded_bytes")
    val total = active?.total ?: task.optLong("total_bytes")
    val done = active?.segments ?: task.optInt("completed_segments")
    val count = active?.count ?: task.optInt("total_segments")
    val percent = when {
        count > 0 -> done * 100 / count
        total > 0 -> (bytes * 100 / total).toInt().coerceIn(0, 100)
        else -> null
    }
    val status = when {
        active?.finalizing == true -> stringResource(R.string.saving)
        active != null -> stringResource(R.string.download_speed_prefix) + amount(active.speed) + "/s"
        task.s("status") == "failed" -> stringResource(R.string.download_failed)
        else -> stringResource(R.string.paused)
    }
    var removing by remember { mutableStateOf(false) }
    val playable = if (active == null) store.canDownload else active.endpoint.isNotEmpty() && !active.finalizing
    val detail = when {
        count > 0 -> androidx.compose.ui.res.pluralStringResource(R.plurals.segment_count, count, done, count)
        total > 0 -> amount(bytes) + " / " + amount(total)
        bytes > 0 -> amount(bytes)
        else -> ""
    }
    Group {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically) {
            FilledTonalIconButton({
                store.downloadVideo(task.s("url"), task.s("title"), key = key, play = true)
            }, enabled = playable) {
                if (playable) Icon(Icons.Rounded.PlayArrow, stringResource(R.string.play))
                else Icon(Icons.Rounded.Download, stringResource(R.string.download))
            }
            Column(Modifier.weight(1f).padding(horizontal = 8.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(task.s("title"), maxLines = 1, overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.titleSmall)
                val summary = status + (percent?.let { " · $it%" } ?: "")
                Text(summary + if (detail.isNotEmpty()) " · $detail" else "",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (percent != null) LinearProgressIndicator({ percent / 100f }, Modifier.fillMaxWidth().height(3.dp))
            }
            if (active == null) {
                TextButton({ store.downloadVideo(task.s("url"), task.s("title"), key = key) },
                    enabled = store.canDownload, contentPadding = PaddingValues(4.dp),
                    modifier = Modifier.widthIn(min = 48.dp)) { Text(stringResource(R.string.resume)) }
                var options by remember { mutableStateOf(false) }
                Box {
                    IconButton({ options = true }) { Icon(Icons.Rounded.MoreHoriz, stringResource(R.string.download_options)) }
                    DropdownMenu(options, { options = false }) {
                        DropdownMenuItem({ Text(stringResource(R.string.remove_download), color = MaterialTheme.colorScheme.error) },
                            { options = false; removing = true })
                    }
                }
            } else if (!active.finalizing) {
                TextButton({ active.worker?.cancel() }) { Text(stringResource(R.string.pause)) }
            }
        }
    }
    if (removing) Confirm(stringResource(R.string.confirm_remove_download), stringResource(R.string.clear_cached_data), stringResource(R.string.remove), { removing = false }) {
        if (runCatching { UUID.fromString(key).toString() }.getOrNull() == key && store.transfers.none { it.key == key }) {
            File(store.root, "incoming").listFiles()?.filter { it.name == key || it.name.startsWith("$key.") }
                ?.forEach { it.deleteRecursively() }
            store.change("task", "id" to key, "url" to task.s("url"), "status" to "canceled")
        }
    }
}

@Composable
private fun DownloadLimit(label: Int, value: Int, max: Int, change: (Int) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(label), Modifier.weight(1f))
        Box {
            TextButton({ open = true }) {
                Text(value.toString())
                Icon(Icons.Rounded.ArrowDropDown, null)
            }
            DropdownMenu(open, { open = false }) {
                for (number in 1..max) DropdownMenuItem({ Text(number.toString()) }, {
                    change(number)
                    open = false
                })
            }
        }
    }
}
