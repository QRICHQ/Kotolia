package com.siulyn.kotolia.library

import android.os.SystemClock
import androidx.compose.runtime.*
import com.siulyn.kotolia.app.LibraryStore
import com.siulyn.kotolia.core.RowData
import com.siulyn.kotolia.core.list
import com.siulyn.kotolia.core.s
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

private const val serverPrefix = "server:"
internal const val deviceScope = "device"

internal val MediaServer.scope get() = serverPrefix + id
internal fun String.isServerScope() = startsWith(serverPrefix)
internal val RowData.serverId get() = s("url").takeIf { it.startsWith("nas://") }?.removePrefix("nas://")?.substringBefore('/')
internal val MediaServer.isCatalog get() = kind in setOf("jellyfin", "emby", "plex")

/** Titles from one server, ready to stand beside local films. */
internal class RemoteShelf(val server: MediaServer) {
    var items by mutableStateOf(emptyList<RowData>())
    /** The libraries of a media server, in the server's own order. */
    var libraries by mutableStateOf(emptyList<RemoteLibrary>())
    var wall by mutableStateOf<RemoteWall?>(null)
    /** Films on a share whose frames are ready, so the stage never opens on a blank picture. */
    var framed by mutableStateOf(emptyList<RowData>())
    var loading by mutableStateOf(true)
    var failure by mutableIntStateOf(0)
}

internal class RemoteShelves(private val store: LibraryStore) {
    var shelves by mutableStateOf(emptyList<RemoteShelf>())
        private set
    private var work: Job? = null
    private val folders = mutableMapOf<String, RemoteFolder>()

    /** Browsing keeps its place while a film plays or another tab is open. */
    fun folder(server: MediaServer) = folders.getOrPut(server.payload().toString()) { RemoteFolder(server) }

    fun named(id: String?) = shelves.find { it.server.id == id }?.server

    /** Keep shelves that already have titles. A changed account or an explicit retry reads the server again. */
    fun refresh(retry: String? = null) {
        val previous = work
        work = store.launch {
            previous?.cancelAndJoin()
            val servers = MediaAccounts(store).all()
            shelves = servers.map { server ->
                shelves.find { it.server.id == server.id && it.server.payload().toString() == server.payload().toString() }
                    ?: RemoteShelf(server)
            }
            supervisorScope {
                shelves.filter { it.items.isEmpty() || it.server.id == retry }.forEach { launch { load(it) } }
            }
        }
    }

    private suspend fun load(shelf: RemoteShelf) {
        shelf.loading = true
        shelf.failure = 0
        try {
            val root = RemoteMedia.list(shelf.server).list("items")
            if (!shelf.server.isCatalog) shelf.items = root.take(18) // Folders come first and show their own contents.
            else {
                val libraries = root.filter { it.optBoolean("Folder") }.map { RemoteLibrary(shelf.server, it) }
                // Enough for the stage and the first screen. The other libraries are read when they scroll into view.
                val first = libraries.take(3)
                coroutineScope { first.forEach { launch { it.open() } } }
                first.firstOrNull { it.failure != 0 && first.all { row -> row.titles == null } }?.let { shelf.failure = it.failure }
                shelf.items = first.flatMap { it.titles.orEmpty().take(18) }.distinctBy { it.s("ID") + it.s("Source") }.take(18)
                shelf.wall = RemoteWall(libraries)
                shelf.libraries = libraries
            }
        } catch (e: CancellationException) { throw e }
        catch (e: Exception) { shelf.failure = serverError(e) }
        finally { shelf.loading = false }
        if (!shelf.server.isCatalog) frame(shelf)
    }

    private suspend fun frame(shelf: RemoteShelf) {
        val folder = folder(shelf.server)
        val films = shelf.items.filter { it.s("Source").isNotEmpty() }.toMutableList()
        for (child in shelf.items.filter { it.optBoolean("Folder") }.take(4)) {
            if (films.size >= 5) break
            folder.peek(child.s("ID"))
            films += folder.peeks[child.s("ID")]?.list("items").orEmpty().filter { it.s("Source").isNotEmpty() }.take(2)
        }
        shelf.framed = films.take(5).filter {
            try { RemoteStills.frame(store, shelf.server, it.s("Source"), large = false) != null }
            catch (e: CancellationException) { throw e }
            catch (_: Exception) { false }
        }
    }
}

/** The folder being browsed inside a server scope. */
internal class RemoteFolder(val server: MediaServer) {
    var path by mutableStateOf(emptyList<RowData>())
        private set
    var rows by mutableStateOf(emptyList<RowData>())
        private set
    var more by mutableStateOf(false)
        private set
    var loading by mutableStateOf(true)
        private set
    var failure by mutableIntStateOf(0)
        private set
    var query by mutableStateOf("")
    var attempt by mutableIntStateOf(0)
        private set
    /** Which way the last step went: 1 deeper, -1 back up, 0 for neither. */
    var direction = 0
        private set
    /** Where the page stood when each folder on the path was entered. */
    val places = ArrayDeque<Pair<Int, Int>>()
    /** First pages already read, by folder. Covers show them and opening the folder starts from them. */
    val peeks = mutableStateMapOf<String, RowData>()
    private val peeking = Semaphore(2)
    private var next = 0
    private var loaded = -1
    private var shownAt = 0L
    val title get() = path.lastOrNull()?.s("Title") ?: server.name
    val visible get() = rows.filter { it.s("Title").contains(query, true) }
    private val key get() = path.lastOrNull()?.s("ID").orEmpty()

    private fun show(target: List<RowData>, step: Int) {
        path = target
        direction = step
        rows = emptyList()
        query = ""
        next = 0
        failure = 0
        attempt++
        peeks[key]?.let {
            take(it)
            loaded = attempt
            loading = false
        }
    }
    private fun take(page: RowData) {
        if (next == 0) shownAt = SystemClock.uptimeMillis()
        rows = (if (next == 0) emptyList() else rows) + page.list("items")
        next = page.optInt("next")
        more = page.optBoolean("more")
    }
    fun enter(folder: RowData, at: Pair<Int, Int> = 0 to 0) {
        places.addLast(at)
        show(path + folder, 1)
    }
    fun open(folder: RowData, at: Pair<Int, Int> = 0 to 0) {
        places.clear()
        places.addLast(at)
        show(listOf(folder), 1)
    }
    fun up() = show(path.dropLast(1), -1)
    /** Keep this many folders of the path. */
    fun back(depth: Int) = show(path.take(depth), -1)
    fun reload() {
        peeks.clear()
        show(path, 0)
    }
    fun loadMore() { attempt++ }

    /** Rows that appear with their folder slide in with it. Rows scrolled into view later do not. */
    fun justShown() = SystemClock.uptimeMillis() - shownAt < 500

    suspend fun peek(id: String) {
        if (id in peeks) return
        try { peeking.withPermit { if (id !in peeks) peeks[id] = RemoteMedia.list(server, id) } }
        catch (e: CancellationException) { throw e }
        catch (_: Exception) { /* The folder itself reports the problem when it is opened. */ }
    }

    suspend fun load() {
        val turn = attempt
        if (turn == loaded) return
        loading = true
        failure = 0
        try {
            val first = next == 0
            val page = RemoteMedia.list(server, key, next)
            if (first) peeks[key] = page
            take(page)
            loaded = turn
        } catch (e: CancellationException) { throw e }
        catch (e: Exception) { failure = serverError(e) }
        finally { loading = false }
    }
}
