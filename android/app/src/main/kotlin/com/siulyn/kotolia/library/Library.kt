package com.siulyn.kotolia.library

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.siulyn.kotolia.R
import com.siulyn.kotolia.app.LibraryStore
import com.siulyn.kotolia.core.RowData
import com.siulyn.kotolia.core.list
import com.siulyn.kotolia.core.s
import com.siulyn.kotolia.shared.*

@Composable
private fun LibraryAction(icon: ImageVector, label: Int, onClick: () -> Unit) {
    IconButton(onClick = onClick) {
        Icon(icon, stringResource(label), modifier = Modifier.size(24.dp))
    }
}

@Composable
internal fun Library(store: LibraryStore, open: () -> Unit) {
    var searching by rememberSaveable { mutableStateOf(false) }
    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    var network by rememberSaveable { mutableStateOf(false) }
    var creating by rememberSaveable { mutableStateOf(false) }
    var editId by rememberSaveable { mutableStateOf<String?>(null) }
    var moveId by rememberSaveable { mutableStateOf<String?>(null) }
    var deleteFolder by rememberSaveable { mutableStateOf(false) }
    var removeId by rememberSaveable { mutableStateOf<String?>(null) }
    var inspecting by remember { mutableStateOf<Pair<MediaServer, RowData>?>(null) }
    val media = remember(store.state) { store.media }
    val folders = remember(store.state) { store.state.list("folders") }
    val series = remember(store.state) { store.state.list("series") }
    val shelves = store.remote.shelves
    val scope = store.libraryFolder
    val current = folders.find { it.s("id") == scope }
    val server = shelves.firstOrNull { it.server.scope == scope }?.server
    val folder = server?.let(store.remote::folder)
    val all = remember(media, series) { LibraryContents(media, "all", "", series) }
    val grid = if (scope == "all") all else remember(media, scope, series) { LibraryContents(media, scope, "", series) }
    // Keep the scroll position while a series replaces the shelf.
    val shelf = rememberLazyGridState()
    val chosen = shelves.find { it.server.scope == scope }
    val remoteItems = chosen?.items.orEmpty()
    val framed = chosen?.framed.orEmpty()
    // Every scope has its own film in front. Inside a server's folder the titles themselves come first.
    val onStage = when {
        server == null -> grid
        folder?.path?.isNotEmpty() == true -> remember { LibraryContents(emptyList(), "all", "") }
        else -> remember(server, remoteItems, framed, media) { LibraryContents(stageTitles(server, remoteItems, framed, media), "all", "") }
    }
    val pager = key(scope) { rememberPagerState { onStage.featured.size } }
    val choices = buildList {
        add(CollectionChoice("all", stringResource(R.string.all_videos), Icons.Rounded.VideoLibrary))
        if (shelves.isNotEmpty()) add(CollectionChoice(deviceScope, stringResource(R.string.source_device), Icons.Rounded.PhoneAndroid))
        shelves.forEach { add(CollectionChoice(it.server.scope, it.server.name, it.server.type.icon)) }
        add(CollectionChoice("favorites", stringResource(R.string.favorites), Icons.Rounded.Star))
        folders.forEach { add(CollectionChoice(it.s("id"), it.s("title"), Icons.Rounded.Folder)) }
        if (folders.isNotEmpty()) add(CollectionChoice("", stringResource(R.string.unfiled), Icons.Rounded.Inbox))
    }
    LaunchedEffect(Unit) { store.remote.refresh() }
    LaunchedEffect(folder, folder?.attempt) { folder?.load() }
    LaunchedEffect(scope, choices.size) { if (choices.none { it.id == scope } && !scope.isServerScope()) store.libraryFolder = "all" }
    BackHandler(scope != "all") {
        if (folder != null && folder.path.isNotEmpty()) folder.up() else store.libraryFolder = "all"
    }
    val active = series.find { it.s("id") == selected }
    BackHandler(selected != null) { selected = null }
    if (network) AddServer(store, { network = false }) {
        network = false
        store.libraryFolder = it.scope
    }
    inspecting?.let { (from, item) -> MovieInformation(store, from, item) { inspecting = null } }
    if (searching) LibrarySearch(store, media) { searching = false }
    if (creating) SeriesNameDialog(store, { creating = false }, folder = current?.s("id").orEmpty()) { id ->
        if (scope == "favorites") store.libraryFolder = "all"
        selected = id
    }
    LaunchedEffect(selected, active == null) { if (active == null) selected = null }
    val actions = LibraryActions(
        choose = { store.libraryFolder = it }, connect = { network = true }, episodes = { selected = it },
        move = { moveId = it }, remove = { removeId = it },
        // Plain files have nothing more to say about themselves, so they start right away.
        inspect = { from, item -> if (from.isCatalog) inspecting = from to item else store.openRemote(item) },
        remote = { id, item, play ->
            store.remote.named(id)?.let { from ->
                when {
                    item.optBoolean("Folder") -> store.remote.folder(from).open(item)
                    play -> store.openRemote(item, RemoteMedia.cachedPoster(from, item.s("Poster")))
                    else -> inspecting = from to item
                }
            }
        },
    )
    PageSlide(active, forward = { _, target -> target != null }, key = { it?.s("id") }) { shown ->
        if (shown != null) SeriesDetail(store, shown, { selected = null }, { removeId = it })
        else LibraryHome(store, all, grid, onStage, folder, shelf, pager, choices, actions,
            folderMenu = if (current == null) null else ({ FolderActions({ editId = scope }, { deleteFolder = true }) }),
            tools = {
                if (media.isNotEmpty()) LibraryAction(Icons.Rounded.Search, R.string.search_videos) { searching = true }
                AddMenu(open, { network = true }, { creating = true }, { editId = "" })
            },
            welcome = { if (shelves.isEmpty() && all.isEmpty) Welcome(open, { network = true }) { store.tab = 0 } })
    }
    editId?.let { key ->
        val folderItem = if (key.isEmpty()) RowData() else folders.find { it.s("id") == key }
        if (folderItem != null) EditFolder(folderItem, stringResource(R.string.new_folder), { editId = null }) {
            store.change("folder", "id" to key, "title" to it)
        }
    }
    if (deleteFolder && current != null) {
        Confirm(stringResource(R.string.confirm_delete_folder), stringResource(R.string.keep_folder_videos),
            stringResource(R.string.delete), { deleteFolder = false }) {
            store.change("removeFolder", "id" to current.s("id"))
            store.libraryFolder = "all"
        }
    }
    moveId?.let { key ->
        media.find { it.s("id") == key }?.let { video ->
            FolderPicker(folders, video.s("folder"), { moveId = null }) { id ->
                store.change("moveMedia", "id" to key, "folder" to id)
                moveId = null
            }
        }
    }
    removeId?.let { key ->
        media.find { it.s("id") == key }?.let { item ->
            val message = when {
                item.s("kind") == "online_stream" -> R.string.remove_stream_detail
                item.s("reference").isNotEmpty() -> R.string.remove_link_detail
                else -> R.string.remove_copy_detail
            }
            Confirm(
                stringResource(R.string.confirm_remove_video),
                item.s("title") + "\n\n" + stringResource(message),
                stringResource(R.string.remove), { removeId = null },
            ) { store.removeMedia(item) }
        }
    }
}

@Composable
private fun AddMenu(open: () -> Unit, connect: () -> Unit, series: () -> Unit, folder: () -> Unit) {
    var adding by remember { mutableStateOf(false) }
    val ink = MaterialTheme.colorScheme.onSurface
    Box {
        LibraryAction(Icons.Rounded.Add, R.string.series_add_menu) { adding = true }
        PopMenu(adding, { adding = false }) {
            @Composable
            fun entry(label: Int, icon: ImageVector, action: () -> Unit) = PopMenuItem(
                { Text(stringResource(label), color = ink) }, { adding = false; action() }, leadingIcon = { Icon(icon, null) })
            entry(R.string.import_video, Icons.Rounded.VideoFile, open)
            entry(R.string.server_add, Icons.Rounded.Dns, connect)
            entry(R.string.series_new, Icons.Rounded.VideoLibrary, series)
            entry(R.string.new_folder, Icons.Rounded.CreateNewFolder, folder)
        }
    }
}
