package com.siulyn.kotolia.library

import androidx.compose.animation.Crossfade
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.siulyn.kotolia.R
import com.siulyn.kotolia.app.LibraryStore
import com.siulyn.kotolia.core.*
import com.siulyn.kotolia.shared.SectionHeader
import com.siulyn.kotolia.shared.pressScale
import com.siulyn.kotolia.shared.Motion
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.ui.graphics.graphicsLayer
import kotlinx.coroutines.*

/** One server's titles on the library's front page. */
@Composable
internal fun RemoteRail(store: LibraryStore, shelf: RemoteShelf, all: () -> Unit, open: (RowData) -> Unit) {
    val colors = MaterialTheme.colorScheme
    Column(Modifier.padding(bottom = 14.dp)) {
        SectionHeader(shelf.server.name, action = all)
        if (shelf.failure != 0) ShelfFailure(shelf.failure) { store.remote.refresh(shelf.server.id) }
        else if (shelf.items.isEmpty() && !shelf.loading) Text(stringResource(R.string.network_storage_empty),
            Modifier.padding(horizontal = 20.dp), color = colors.onSurfaceVariant)
        else PosterRow(store, shelf.server, shelf.items, open)
    }
}

/** Without titles yet, empty frames hold the place. */
@Composable
private fun PosterRow(store: LibraryStore, server: MediaServer, titles: List<RowData>, open: (RowData) -> Unit) {
    LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(10.dp),
        userScrollEnabled = titles.isNotEmpty()) {
        if (titles.isEmpty()) items(4) {
            Box(Modifier.width(if (server.isCatalog) 116.dp else 172.dp).aspectRatio(if (server.isCatalog) 2f / 3f else 1.6f)
                .background(MaterialTheme.colorScheme.surface.copy(.6f), RoundedCornerShape(14.dp)))
        } else items(titles, key = { it.s("ID") + it.s("Source") }) { item ->
            Box(Modifier.width(if (item.s("Poster").isEmpty()) 172.dp else 116.dp)) { ServerPoster(store, server, item) { open(item) } }
        }
    }
}

/** A media server's front page: one row of posters for each of its libraries. */
internal fun LazyGridScope.remoteLibraries(store: LibraryStore, shelf: RemoteShelf, folder: RemoteFolder, place: () -> Pair<Int, Int>, reload: () -> Unit, open: (RowData) -> Unit) {
    val whole: LazyGridItemSpanScope.() -> GridItemSpan = { GridItemSpan(maxLineSpan) }
    shelf.libraries.forEachIndexed { index, library ->
        val titles = library.titles
        if (titles?.isEmpty() == true) return@forEachIndexed
        item("library-" + library.folder.s("ID"), span = whole) {
            LaunchedEffect(library) { library.open() }
            val scope = rememberCoroutineScope()
            Column(Modifier.padding(bottom = 14.dp)) {
                Row(Modifier.padding(end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    SectionHeader(library.folder.s("Title"), Modifier.weight(1f)) { folder.open(library.folder, place()) }
                    if (index == 0) IconButton(reload, enabled = !shelf.loading) { Icon(Icons.Rounded.Refresh, stringResource(R.string.nas_reload)) }
                }
                if (library.failure != 0 && titles == null) ShelfFailure(library.failure) { scope.launch { library.open() } }
                else PosterRow(store, shelf.server, titles.orEmpty().take(18), open)
            }
        }
    }
}

@Composable
private fun ShelfFailure(message: Int, retry: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(Modifier.padding(horizontal = 20.dp).fillMaxWidth()
        .background(colors.surface.copy(.8f), RoundedCornerShape(16.dp)).padding(start = 16.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(message), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
        TextButton(retry) { Text(stringResource(R.string.nas_retry)) }
    }
}

/** Below the libraries, everything on the server keeps coming for as long as one scrolls. */
internal fun LazyGridScope.remoteWall(store: LibraryStore, server: MediaServer, wall: RemoteWall, posters: Int, films: Int, open: (RowData) -> Unit) {
    val whole: LazyGridItemSpanScope.() -> GridItemSpan = { GridItemSpan(maxLineSpan) }
    val rows = wall.rows
    item("wall-heading", span = whole) { SectionHeader(stringResource(R.string.server_all_titles), Modifier.padding(top = 6.dp)) }
    items(rows.size, key = { "wall-" + rows[it].s("ID") + rows[it].s("Source") }, span = { GridItemSpan(films) }) { index ->
        // Start reading a few rows early, so scrolling does not run into the end.
        if (index == rows.size - posters * 3) LaunchedEffect(rows.size) { wall.more() }
        Box(Modifier.shelfInsets(index, posters, gap = 10.dp)) { ServerPoster(store, server, rows[index], wide = false) { open(rows[index]) } }
    }
    if (!wall.ended) item("wall-more", span = whole) {
        val scope = rememberCoroutineScope()
        LaunchedEffect(rows.size) { wall.more() }
        Column(Modifier.fillMaxWidth().padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            if (wall.failure == 0) CircularProgressIndicator() else {
                Text(stringResource(wall.failure))
                TextButton({ scope.launch { wall.more() } }) { Text(stringResource(R.string.nas_retry)) }
            }
        }
    }
}

/** A server scope browses in place, below the same row of chips. */
internal fun LazyGridScope.remoteFolder(
    store: LibraryStore, folder: RemoteFolder, posters: Int, films: Int, place: () -> Pair<Int, Int>, open: (MediaServer, RowData) -> Unit,
) {
    val whole: LazyGridItemSpanScope.() -> GridItemSpan = { GridItemSpan(maxLineSpan) }
    item("remote-heading", span = whole) {
        Row(Modifier.fillMaxWidth().padding(start = if (folder.path.isEmpty()) 20.dp else 8.dp, end = 8.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically) {
            if (folder.path.isNotEmpty()) IconButton(folder::up) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.back))
            }
            Column(Modifier.weight(1f)) {
                if (folder.path.isNotEmpty()) Trail(folder)
                Text(folder.title, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            IconButton(folder::reload, enabled = !folder.loading) { Icon(Icons.Rounded.Refresh, stringResource(R.string.nas_reload)) }
        }
    }
    if (folder.rows.size > 8 || folder.query.isNotEmpty()) item("remote-search", span = whole) {
        TextField(folder.query, { folder.query = it }, Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 14.dp),
            shape = CircleShape, singleLine = true, leadingIcon = { Icon(Icons.Rounded.Search, null) },
            placeholder = { Text(stringResource(R.string.nas_search)) },
            colors = TextFieldDefaults.colors(
                focusedContainerColor = MaterialTheme.colorScheme.surface, unfocusedContainerColor = MaterialTheme.colorScheme.surface,
                focusedIndicatorColor = androidx.compose.ui.graphics.Color.Transparent,
                unfocusedIndicatorColor = androidx.compose.ui.graphics.Color.Transparent))
    }
    // Posters stand three abreast. Folders and plain files are wide, so names stay readable.
    val rows = folder.visible
    val portrait = rows.isNotEmpty() && rows.all { it.s("Poster").isNotEmpty() } && !(folder.path.isEmpty() && rows.all { it.optBoolean("Folder") })
    val columns = if (portrait) posters else films
    items(rows.size, key = { "remote-" + rows[it].s("ID") + rows[it].s("Source") + it },
        span = { GridItemSpan(if (portrait) films else posters) }) { index ->
        val item = rows[index]
        Box(Modifier.animateItem(fadeInSpec = null).arrive(folder, index).shelfInsets(index, columns, gap = 10.dp)) {
            ServerPoster(store, folder.server, item, wide = !portrait, known = folder.path.map { it.s("Title") }) {
                if (item.optBoolean("Folder")) folder.enter(item, place()) else open(folder.server, item)
            }
        }
    }
    item("remote-status", span = whole) {
        Column(Modifier.fillMaxWidth().padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            when {
                folder.loading -> CircularProgressIndicator()
                folder.failure != 0 -> {
                    Text(stringResource(folder.failure))
                    TextButton(folder::loadMore) { Text(stringResource(R.string.nas_retry)) }
                }
                folder.more -> {
                    // Reached by scrolling, so the next page follows without another tap.
                    if (folder.query.isEmpty()) LaunchedEffect(folder.rows.size) { folder.loadMore() }
                    TextButton(folder::loadMore) { Text(stringResource(R.string.nas_more)) }
                }
                rows.isEmpty() -> Text(stringResource(R.string.network_storage_empty), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
internal fun rememberPoster(server: MediaServer, id: String): android.graphics.Bitmap? {
    val image by produceState(RemoteMedia.cachedPoster(server, id), server.id, id) {
        if (id.isNotEmpty() && value == null) value = try { RemoteMedia.poster(server, id) }
        catch (e: CancellationException) { throw e }
        catch (_: Exception) { null }
    }
    return image
}

/** Where this folder sits. Each step leads back to it. */
@Composable
private fun Trail(folder: RemoteFolder) {
    Row(Modifier.horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically) {
        val ink = MaterialTheme.colorScheme.onSurfaceVariant
        (listOf(folder.server.name) + folder.path.dropLast(1).map { it.s("Title") }).forEachIndexed { depth, name ->
            Text(name, Modifier.clip(RoundedCornerShape(8.dp)).clickable { folder.back(depth) }.padding(vertical = 4.dp),
                color = ink, style = MaterialTheme.typography.bodySmall, maxLines = 1)
            Icon(Icons.Rounded.ChevronRight, null, Modifier.size(16.dp), tint = ink.copy(.6f))
        }
    }
}

/** Contents come in from the side the folder lies on, one after the other. */
@Composable
private fun Modifier.arrive(folder: RemoteFolder, index: Int): Modifier {
    val way = folder.direction
    val shown = remember(folder.attempt) { Animatable(if (folder.justShown() && index < 14) 0f else 1f) }
    LaunchedEffect(shown) { if (shown.value < 1f) shown.animateTo(1f, tween(360, 22 * index, Motion.Settle)) }
    return graphicsLayer {
        alpha = shown.value
        translationX = (1f - shown.value) * way * 44.dp.toPx()
        translationY = if (way == 0) (1f - shown.value) * 18.dp.toPx() else 0f
    }
}

@Composable
private fun ServerPoster(store: LibraryStore, server: MediaServer, item: RowData, wide: Boolean = item.s("Poster").isEmpty(),
                         known: List<String> = emptyList(), click: () -> Unit) {
    val folder = item.optBoolean("Folder")
    val press = remember { MutableInteractionSource() }
    val file = if (server.isCatalog) null else item.fileTitle
    // The path above already names the show, so its episodes need not repeat it.
    val detail = item.s("Detail").split("  ·  ").filterNot { it in known }.joinToString("  ·  ").ifEmpty { file?.second.orEmpty() }
    val watched = store.media.find { it.s("url") == item.s("Source") && item.s("Source").isNotEmpty() }
        ?.let { if (it.optLong("duration") > 0) it.optLong("position").toFloat() / it.optLong("duration") else 0f } ?: 0f
    Column(Modifier.pressScale(press).clickable(press, null, onClick = click)) {
        Box(Modifier.fillMaxWidth().aspectRatio(if (wide) 1.6f else 2f / 3f).clip(RoundedCornerShape(14.dp))) {
            if (folder && item.s("Poster").isEmpty()) FolderCover(store, server, item, press) else MiniCover(store, server, item)
            if (watched > 0f) WatchedBar(watched.coerceAtMost(1f), Modifier.align(Alignment.BottomCenter).padding(8.dp))
        }
        Text(file?.first ?: item.s("Title"), Modifier.padding(top = 8.dp, start = 2.dp), style = MaterialTheme.typography.titleSmall,
            maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (detail.isNotEmpty()) Text(detail, Modifier.padding(top = 2.dp, start = 2.dp),
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
