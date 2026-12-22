package com.siulyn.kotolia.downloads

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.siulyn.kotolia.R
import com.siulyn.kotolia.app.LibraryStore
import com.siulyn.kotolia.core.RowData
import com.siulyn.kotolia.core.list
import com.siulyn.kotolia.core.s
import com.siulyn.kotolia.library.CoverOrigin
import com.siulyn.kotolia.library.VideoCover
import com.siulyn.kotolia.library.VideoMenu
import com.siulyn.kotolia.library.WatchedBar
import com.siulyn.kotolia.library.displayTitle
import com.siulyn.kotolia.library.isEpisode
import com.siulyn.kotolia.library.openMedia
import com.siulyn.kotolia.library.removeMedia
import com.siulyn.kotolia.shared.Confirm
import com.siulyn.kotolia.shared.EmptyState
import com.siulyn.kotolia.shared.clock
import com.siulyn.kotolia.shared.pressScale
import com.siulyn.kotolia.shared.sizeText
import java.io.File
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import com.siulyn.kotolia.shared.PopMenu
import com.siulyn.kotolia.shared.PopMenuItem
import com.siulyn.kotolia.shared.SoftProgress

private fun amount(bytes: Long) = when {
    bytes >= 1_000_000 -> sizeText(bytes)
    bytes >= 1000 -> "%.1f KB".format(bytes / 1000.0)
    else -> "$bytes B"
}

/** What is on its way first, then the saved films as covers, like everywhere else in the library. */
@Composable
internal fun Downloads(store: LibraryStore) {
    val tasks = store.state.list("tasks")
    val media = store.media
    val finished = remember(media) { media.filter { it.s("kind") == "downloaded" } }
    var removing by remember { mutableStateOf<RowData?>(null) }
    LazyVerticalGrid(GridCells.Adaptive(150.dp), Modifier.fillMaxSize(), contentPadding = PaddingValues(horizontal = 18.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        val whole: LazyGridItemSpanScope.() -> GridItemSpan = { GridItemSpan(maxLineSpan) }
        if (tasks.isEmpty() && finished.isEmpty()) item(span = whole) {
            EmptyState(Icons.Rounded.DownloadForOffline, stringResource(R.string.no_downloads_yet), stringResource(R.string.no_downloads))
        }
        if (tasks.isNotEmpty()) item("active", span = whole) { ShelfTitle(R.string.downloads_active, tasks.size) }
        items(tasks, key = { it.s("id") }, span = { GridItemSpan(maxLineSpan) }) { DownloadRow(store, it, Modifier.animateItem()) }
        if (finished.isNotEmpty()) {
            item("saved", span = whole) {
                ShelfTitle(R.string.downloaded, finished.size, Modifier.padding(top = if (tasks.isEmpty()) 0.dp else 14.dp))
            }
            item("space", span = whole) { SavedSpace(store, finished) }
        }
        items(finished, key = { it.s("id") }) { SavedFilm(store, it, Modifier.animateItem()) { removing = it } }
    }
    removing?.let { video ->
        Confirm(stringResource(R.string.confirm_remove_video), video.s("title") + "\n\n" + stringResource(R.string.remove_copy_detail),
            stringResource(R.string.remove), { removing = null }) { store.removeMedia(video) }
    }
}

/** How much the saved films take up beside what is still free. */
@Composable
private fun SavedSpace(store: LibraryStore, films: List<RowData>) {
    val space by produceState<Pair<Long, Long>?>(null, films) {
        value = withContext(Dispatchers.IO) { films.sumOf { File(store.root, it.s("path")).length() } to store.root.usableSpace }
    }
    val colors = MaterialTheme.colorScheme
    Surface(Modifier.fillMaxWidth(), shape = CircleShape) {
        Row(Modifier.heightIn(min = 48.dp).padding(horizontal = 16.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            Icon(Icons.Rounded.Storage, null, Modifier.size(19.dp), tint = colors.primary)
            Text(space?.let { sizeText(it.first) } ?: " ", style = MaterialTheme.typography.labelLarge)
            SoftProgress({ space?.let { (used, free) -> (used.toFloat() / (used + free).coerceAtLeast(1)).coerceAtLeast(.02f) } ?: 0f },
                Modifier.weight(1f).height(5.dp))
            space?.let { Text(stringResource(R.string.space_free, sizeText(it.second)), color = colors.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall) }
        }
    }
}

@Composable
private fun ShelfTitle(label: Int, count: Int, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth().semantics(mergeDescendants = true) { heading() }, Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
        Text(stringResource(label), style = MaterialTheme.typography.titleLarge)
        Text(count.toString(), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.titleSmall)
    }
}

@Composable
private fun SavedFilm(store: LibraryStore, video: RowData, modifier: Modifier, remove: () -> Unit) {
    val press = remember { MutableInteractionSource() }
    val origin = remember(video.s("id")) { CoverOrigin() }
    val length = video.optLong("duration")
    val watched = if (length > 0) (video.optLong("position").toFloat() / length).coerceIn(0f, 1f) else 0f
    Column(modifier.fillMaxWidth().pressScale(press)
        .clickable(press, null, onClickLabel = stringResource(R.string.play)) { store.openMedia(video, origin) }) {
        Box(Modifier.fillMaxWidth().aspectRatio(1.6f)) {
            VideoCover(store, video, Modifier.matchParentSize(), origin = origin)
            if (watched > 0f) WatchedBar(watched, Modifier.align(Alignment.BottomCenter).padding(8.dp))
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).padding(start = 2.dp)) {
                Text(video.displayTitle, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall)
                val detail = listOfNotNull(
                    if (video.isEpisode) stringResource(R.string.library_episode, video.optInt("episode")) else null,
                    clock(length).takeIf { length > 0 }).joinToString("  ")
                if (detail.isNotEmpty()) Text(detail, maxLines = 1, style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            VideoMenu(store, video, remove = remove)
        }
    }
}

@Composable
private fun DownloadRow(store: LibraryStore, task: RowData, modifier: Modifier) {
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
    val failed = active == null && task.s("status") == "failed"
    val status = when {
        active?.finalizing == true -> stringResource(R.string.saving)
        active != null -> stringResource(R.string.download_speed_prefix) + amount(active.speed) + "/s"
        failed -> stringResource(R.string.download_failed)
        else -> stringResource(R.string.paused)
    }
    var removing by remember { mutableStateOf(false) }
    val playable = if (active == null) store.canDownload else !active.finalizing && !active.plainTransfer
    val detail = when {
        total > 0 -> amount(bytes) + " / " + amount(total)
        count > 0 -> androidx.compose.ui.res.pluralStringResource(R.plurals.segment_count, count, done, count)
        bytes > 0 -> amount(bytes)
        else -> ""
    }
    val colors = MaterialTheme.colorScheme
    // The title being saved lends its artwork to the download.
    val film = remember(store.state, task) {
        JSONObject((store.playableMedia.find { it.s("url").isNotEmpty() && it.s("url") == task.s("url") } ?: JSONObject().put("id", key)).toString())
            .apply { if (task.s("title").isNotEmpty()) put("title", task.s("title")) }
    }
    Surface(modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large) {
        Row(Modifier.padding(start = 10.dp, top = 10.dp, bottom = 10.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(112.dp, 70.dp).clip(RoundedCornerShape(14.dp))
                .clickable(playable, stringResource(R.string.play)) {
                    store.downloadVideo(task.s("url"), task.s("title"), key = key, play = true)
                }.testTag("downloads.play"), contentAlignment = Alignment.Center) {
                VideoCover(store, film, Modifier.matchParentSize())
                if (playable) Box(Modifier.size(32.dp).background(Color.Black.copy(.5f), CircleShape), contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.PlayArrow, stringResource(R.string.play), Modifier.size(20.dp), tint = Color.White)
                }
            }
            Column(Modifier.weight(1f).padding(start = 14.dp, end = 4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(film.displayTitle, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall)
                Text(status, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall,
                    color = if (failed) colors.error else colors.onSurfaceVariant)
                SoftProgress({ (percent ?: 0) / 100f }, Modifier.fillMaxWidth().padding(top = 2.dp).height(5.dp),
                    if (failed) colors.error else colors.primary)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (percent != null) Text("$percent%", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                    Text(detail, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelSmall,
                        color = colors.onSurfaceVariant)
                }
            }
            if (active == null) {
                var options by remember { mutableStateOf(false) }
                Box {
                    IconButton({ options = true }, Modifier.width(40.dp)) { Icon(Icons.Rounded.MoreHoriz, stringResource(R.string.download_options)) }
                    PopMenu(options, { options = false }) {
                        PopMenuItem({ Text(stringResource(R.string.remove_download), color = colors.error) },
                            { options = false; removing = true })
                    }
                }
                FilledTonalIconButton({ store.downloadVideo(task.s("url"), task.s("title"), key = key) }, enabled = store.canDownload) {
                    Icon(if (failed) Icons.Rounded.Refresh else Icons.Rounded.ArrowDownward,
                        stringResource(if (failed) R.string.cloud_retry else R.string.resume))
                }
            } else if (!active.finalizing) FilledTonalIconButton({ active.worker?.cancel() }) {
                Icon(Icons.Rounded.Pause, stringResource(R.string.pause))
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
