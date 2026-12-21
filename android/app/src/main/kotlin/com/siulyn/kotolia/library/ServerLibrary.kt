package com.siulyn.kotolia.library

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.siulyn.kotolia.R
import com.siulyn.kotolia.app.LibraryStore
import com.siulyn.kotolia.core.*
import kotlinx.coroutines.*

internal enum class ServerKind(val label: String, val example: String, val icon: ImageVector) {
    SMB("SMB 2/3","smb://192.168.1.10/Movies", Icons.Rounded.Storage),
    WEBDAV("WebDAV","https://nas.example.org/dav/", Icons.Rounded.Cloud),
    SFTP("SFTP","sftp://nas.local:22/Movies", Icons.Rounded.Lock),
    NFS("NFS","nfs://192.168.1.10/volume1/video", Icons.Rounded.Dns),
    JELLYFIN("Jellyfin","http://192.168.1.10:8096", Icons.Rounded.PlayCircle),
    EMBY("Emby","http://192.168.1.10:8096/emby", Icons.Rounded.VideoLibrary),
    PLEX("Plex","http://192.168.1.10:32400", Icons.Rounded.Theaters),
    DLNA("DLNA / UPnP","http://192.168.1.10:8200/rootDesc.xml", Icons.Rounded.Tv),
}

@Composable
internal fun NetworkLibrary(store: LibraryStore, close: () -> Unit) {
    val accounts = remember(store) { MediaAccounts(store) }
    val scope = rememberCoroutineScope()
    var servers by remember { mutableStateOf<List<MediaServer>>(emptyList()) }
    var active by remember { mutableStateOf<MediaServer?>(null) }
    var edit by remember { mutableStateOf<MediaServer?>(null) }
    var removing by remember { mutableStateOf<MediaServer?>(null) }
    var provider by remember { mutableStateOf(false) }
    var devices by remember { mutableStateOf<List<RowData>>(emptyList()) }
    var finding by remember { mutableStateOf(false) }
    var status by remember { mutableIntStateOf(0) }
    var folders by remember { mutableStateOf<List<RowData>>(emptyList()) }
    fun back() {
        when {
            edit != null -> edit = null
            folders.isNotEmpty() -> folders = folders.dropLast(1)
            active != null -> active = null
            else -> close()
        }
    }
    LaunchedEffect(accounts) {
        try { servers = accounts.all() }
        catch (e: CancellationException) { throw e }
        catch (e: Exception) { status = serverError(e) }
    }
    Dialog(::back, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Surface(Modifier.fillMaxSize()) {
            BackHandler { back() }
            Column(Modifier.fillMaxSize().safeDrawingPadding().imePadding().widthIn(max = 960.dp)) {
                val server = active
                val editing = edit
                Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    if (server == null && editing == null) Spacer(Modifier.width(12.dp))
                    else IconButton(::back) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.back)) }
                    Text(editing?.let { ServerKind.valueOf(it.kind.uppercase()).label }
                        ?: folders.lastOrNull()?.s("Title") ?: server?.name ?: stringResource(R.string.nas_servers),
                        Modifier.weight(1f), style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    IconButton(close) { Icon(Icons.Rounded.Close, stringResource(R.string.nas_close)) }
                }
                when {
                    editing != null -> ServerEditor(editing, servers.any { it.id == editing.id }, accounts) {
                        servers = it
                        edit = null
                    }
                    server != null -> key(server.id, folders.size) {
                        ServerShelf(store, server, folders.lastOrNull()?.s("ID").orEmpty(),
                            enter = { folders = folders + it }, close = close)
                    }
                    else -> LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        if (servers.isEmpty()) item {
                            Row(Modifier.fillMaxWidth().background(Brush.linearGradient(listOf(Color(0xff152e49),Color(0xff186774))),
                                RoundedCornerShape(22.dp)).padding(22.dp), verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text(stringResource(R.string.nas_home), color = Color.White, style = MaterialTheme.typography.headlineSmall)
                                    Text(stringResource(R.string.nas_intro), color = Color.White, style = MaterialTheme.typography.bodyMedium)
                                }
                                Icon(Icons.Rounded.LiveTv, null, Modifier.padding(start = 14.dp).size(46.dp), tint = Color.White)
                            }
                        } else item { Text(stringResource(R.string.nas_saved), style = MaterialTheme.typography.titleLarge) }
                        items(servers, key = { it.id }) { entry ->
                            var menu by remember { mutableStateOf(false) }
                            Surface(onClick = { active = entry }, shape = RoundedCornerShape(18.dp),
                                color = MaterialTheme.colorScheme.surfaceContainer) {
                                Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Rounded.Dns, null, Modifier.padding(10.dp), tint = MaterialTheme.colorScheme.primary)
                                    Column(Modifier.weight(1f)) {
                                        Text(entry.name, style = MaterialTheme.typography.titleMedium)
                                        Text(ServerKind.valueOf(entry.kind.uppercase()).label, style = MaterialTheme.typography.bodySmall)
                                    }
                                    Box {
                                        IconButton({ menu = true }) { Icon(Icons.Rounded.MoreVert, stringResource(R.string.more)) }
                                        DropdownMenu(menu, { menu = false }) {
                                            DropdownMenuItem({ Text(stringResource(R.string.nas_edit)) }, { menu = false; edit = entry })
                                            DropdownMenuItem({ Text(stringResource(R.string.nas_disconnect)) }, { menu = false; removing = entry })
                                        }
                                    }
                                }
                            }
                        }
                        ServerKind.entries.chunked(4).forEachIndexed { index, kinds ->
                            item { Text(stringResource(if (index == 0) R.string.nas_files else R.string.nas_libraries),
                                style = MaterialTheme.typography.titleMedium) }
                            items(kinds.chunked(2)) { pair ->
                                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    for (kind in pair) {
                                        Surface(onClick = { edit = MediaServer(kind = kind.name.lowercase(), name = "", address = "") },
                                            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.055f), shape = RoundedCornerShape(16.dp),
                                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = .45f)),
                                            modifier = Modifier.weight(1f).testTag("server." + kind.name.lowercase())) {
                                            Row(Modifier.heightIn(min = 56.dp).padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                                Icon(kind.icon, null, tint = MaterialTheme.colorScheme.primary)
                                                Text(kind.label, Modifier.padding(start = 9.dp), style = MaterialTheme.typography.labelLarge)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        item {
                            TextButton({
                                finding = true
                                status = 0
                                scope.launch {
                                    try {
                                        devices = RemoteMedia.discover(store)
                                        if (devices.isEmpty()) status = R.string.nas_none
                                    } catch (e: CancellationException) { throw e }
                                    catch (_: Exception) { status = R.string.nas_none }
                                    finally { finding = false }
                                }
                            }, enabled = !finding) {
                                if (finding) CircularProgressIndicator(Modifier.size(20.dp))
                                else Icon(Icons.Rounded.Wifi, null)
                                Text(stringResource(R.string.nas_find), Modifier.padding(start = 10.dp))
                            }
                        }
                        if (status != 0) item { Text(stringResource(status), style = MaterialTheme.typography.bodySmall) }
                        items(devices) { device ->
                            TextButton({ edit = MediaServer(kind = "dlna", name = device.s("Title"), address = device.s("ID")) }) {
                                Text(device.s("Title"))
                            }
                        }
                        item {
                            HorizontalDivider()
                            TextButton({ provider = true }) {
                                Icon(Icons.Rounded.Folder, null)
                                Text(stringResource(R.string.network_storage_pick), Modifier.padding(start = 10.dp))
                            }
                        }
                    }
                }
            }
        }
        removing?.let { server ->
            AlertDialog({ removing = null }, title = { Text(stringResource(R.string.nas_disconnect)) },
                text = { Text(stringResource(R.string.nas_remove_note)) },
                confirmButton = { TextButton({
                    removing = null
                    scope.launch {
                        try { accounts.remove(server.id); servers = accounts.all() }
                        catch (e: CancellationException) { throw e }
                        catch (e: Exception) { status = serverError(e) }
                    }
                }) { Text(stringResource(R.string.nas_disconnect)) } },
                dismissButton = { TextButton({ removing = null }) { Text(stringResource(R.string.nas_cancel)) } })
        }
        if (provider) ProviderFolder(store) { provider = false; close() }
    }
}
