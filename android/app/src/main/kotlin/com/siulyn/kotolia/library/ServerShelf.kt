package com.siulyn.kotolia.library

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.siulyn.kotolia.R
import com.siulyn.kotolia.app.LibraryStore
import com.siulyn.kotolia.core.*
import kotlinx.coroutines.*

@Composable
internal fun ServerShelf(store: LibraryStore, server: MediaServer, folder: String, enter: (RowData) -> Unit, close: () -> Unit) {
    var selection by remember { mutableStateOf<RowData?>(null) }
    selection?.let { movie -> MovieInformation(store, server, movie, { selection = null }, close) }
    var rows by remember { mutableStateOf<List<RowData>>(emptyList()) }
    var more by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(true) }
    var status by remember { mutableIntStateOf(0) }
    var query by remember { mutableStateOf("") }
    var next by remember { mutableIntStateOf(0) }
    var page by remember { mutableIntStateOf(0) }
    LaunchedEffect(page) {
        loading = true
        status = 0
        try {
            val result = RemoteMedia.list(server, folder, next)
            rows = (if (next == 0) emptyList() else rows) + result.list("items")
            next = result.optInt("next")
            more = result.optBoolean("more")
        } catch (e: CancellationException) { throw e }
        catch (e: Exception) { status = serverError(e) }
        finally { loading = false }
    }
    val history = remember(store.state, server.id) {
        store.playbackHistory.filter { it.s("url").startsWith("nas://${server.id}/") && it.optLong("position") > 0 }.take(10)
    }
    val filtered = remember(rows, query) { rows.filter { it.s("Title").contains(query, true) } }
    val all: LazyGridItemSpanScope.() -> GridItemSpan = { GridItemSpan(maxLineSpan) }
    LazyVerticalGrid(GridCells.Adaptive(140.dp), Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
        item(span = all) {
            OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(), shape = RoundedCornerShape(22.dp),
                singleLine = true, leadingIcon = { Icon(Icons.Rounded.Search, null) },
                placeholder = { Text(stringResource(R.string.nas_search)) },
                trailingIcon = { IconButton({ next = 0; page++ }, enabled = !loading) {
                    Icon(Icons.Rounded.Refresh, stringResource(R.string.nas_retry))
                } })
        }
        if (folder.isEmpty() && query.isEmpty() && history.isNotEmpty()) {
            item(span = all) { Text(stringResource(R.string.nas_resume), style = MaterialTheme.typography.titleLarge) }
            item(span = all) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(history) { movie ->
                        Column(Modifier.width(184.dp).clickable { close(); store.openMedia(movie) }) {
                            Box(Modifier.fillMaxWidth().aspectRatio(16f/9f).clip(RoundedCornerShape(16.dp))) {
                                VideoCover(store, movie, Modifier.matchParentSize())
                                Icon(Icons.Rounded.PlayCircle, null, Modifier.align(Alignment.Center).size(36.dp), tint = Color.White)
                                LinearProgressIndicator(progress = {
                                    (movie.optLong("position").toFloat() / movie.optLong("duration").coerceAtLeast(1)).coerceIn(0f,1f)
                                }, Modifier.fillMaxWidth().align(Alignment.BottomCenter))
                            }
                            Text(movie.s("title"), Modifier.padding(top = 6.dp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }
        items(filtered) { entry ->
            ServerPoster(server, entry, root = folder.isEmpty()) {
                if (entry.optBoolean("Folder")) enter(entry)
                else if (server.kind in setOf("jellyfin", "emby", "plex")) selection = entry
                else { close(); store.openRemote(entry) }
            }
        }
        item(span = all) {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                when {
                    loading -> CircularProgressIndicator()
                    status != 0 -> {
                        Text(stringResource(status))
                        TextButton({ page++ }) { Text(stringResource(R.string.nas_retry)) }
                    }
                    more -> TextButton({ page++ }) { Text(stringResource(R.string.nas_more)) }
                    filtered.isEmpty() -> Text(stringResource(R.string.network_storage_empty))
                }
            }
        }
    }
}

@Composable
private fun ServerPoster(server: MediaServer, item: RowData, root: Boolean, click: () -> Unit) {
    val poster = item.s("Poster")
    val ratio = when {
        poster.isEmpty() -> 1.6f
        root && item.optBoolean("Folder") -> 16f / 9f
        else -> 2f / 3f
    }
    var artwork by remember(poster) { mutableStateOf<android.graphics.Bitmap?>(null) }
    LaunchedEffect(poster) {
        if (poster.isNotEmpty()) try { artwork = RemoteMedia.poster(server, poster) }
        catch (e: CancellationException) { throw e }
        catch (_: Exception) { artwork = null }
    }
    Column(Modifier.clickable(onClick = click), verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Box(Modifier.fillMaxWidth().aspectRatio(ratio)
            .clip(RoundedCornerShape(15.dp))
            .background(Brush.linearGradient(listOf(MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.secondaryContainer))),
            contentAlignment = Alignment.Center) {
            val image = artwork
            if (image != null) Image(image.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            else Icon(if (item.optBoolean("Folder")) Icons.Rounded.Folder else Icons.Rounded.LocalMovies,
                null, Modifier.size(38.dp), tint = MaterialTheme.colorScheme.onPrimaryContainer)
        }
        Text(item.s("Title"), style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
        if (item.s("Detail").isNotEmpty()) Text(item.s("Detail"), style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}
