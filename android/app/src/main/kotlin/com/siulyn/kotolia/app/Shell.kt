package com.siulyn.kotolia.app

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.siulyn.kotolia.R
import com.siulyn.kotolia.browser.Browser
import com.siulyn.kotolia.browser.Explore
import com.siulyn.kotolia.core.s
import com.siulyn.kotolia.library.Library
import com.siulyn.kotolia.library.copyVideo
import com.siulyn.kotolia.library.importVideo
import com.siulyn.kotolia.playback.PlaybackScreen
import com.siulyn.kotolia.playback.rememberPlayerOptions
import com.siulyn.kotolia.settings.Settings
import com.siulyn.kotolia.shared.Confirm
import kotlinx.coroutines.*

@Composable
internal fun Shell(store: LibraryStore) {
    val picker =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) {
            if (it != null) store.importVideo(it)
        }
    val open = { picker.launch(arrayOf("video/*")) }
    val tabs = rememberSaveableStateHolder()
    val colors = MaterialTheme.colorScheme
    Surface(Modifier.fillMaxSize(), color = colors.background) {
        Box(Modifier.fillMaxSize()) {
            val media = store.selected
            val page = store.tabs.current
            if (media != null && store.webCaptionSource.isEmpty()) {
                val options = rememberPlayerOptions(store)
                key(media.s("id")) {
                    BackHandler { store.close() }
                    PlaybackScreen(store, media, options)
                }
            } else if (page != null) key(page) {
                Browser(store, page) { destination ->
                    // Explore opens at its root even when a bookmark or history list was saved.
                    if (destination == 0) tabs.removeState(0)
                    store.tab = destination
                    store.tabs.select(null)
                }
            } else
                Column(Modifier.safeDrawingPadding()) {
                    Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                        val tab = store.tab
                        tabs.SaveableStateProvider(tab) {
                            when (tab) {
                                0 -> Explore(store)
                                1 -> Library(store, open)
                                else -> Settings(store)
                            }
                        }
                    }
                    NavigationBar(windowInsets = WindowInsets(0), containerColor = colors.surface) {
                        listOf(
                            stringResource(R.string.explore) to Icons.Rounded.Public,
                            stringResource(R.string.library) to Icons.Rounded.VideoLibrary,
                            stringResource(R.string.settings) to Icons.Rounded.Settings,
                        ).forEachIndexed { index, (label, icon) ->
                            NavigationBarItem(
                                selected = store.tab == index,
                                onClick = { store.tab = index },
                                icon = { Icon(icon, null) },
                                label = { Text(label) },
                            )
                        }
                    }
                }
            store.copyOffer?.takeIf { store.busy.isEmpty() }?.let { uri ->
                Confirm(stringResource(R.string.confirm_copy_video), stringResource(R.string.copy_video_reason), stringResource(R.string.copy),
                    { store.copyOffer = null }) { store.copyVideo(uri) }
            }
            if (store.note.isNotEmpty()) {
                LaunchedEffect(store.note) {
                    delay(3500)
                    store.note = ""
                }
                Surface(
                    Modifier.align(Alignment.TopCenter)
                        .statusBarsPadding()
                        .padding(12.dp)
                        .clickable { store.note = "" },
                    color = colors.inverseSurface,
                    shape = RoundedCornerShape(24.dp),
                ) {
                    Text(
                        store.note,
                        Modifier.padding(16.dp),
                        color = colors.inverseOnSurface,
                        maxLines = 3,
                    )
                }
            }
        }
    }
}
