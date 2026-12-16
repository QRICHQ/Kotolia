package com.siulyn.kotolia.subtitles

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.siulyn.kotolia.R
import com.siulyn.kotolia.app.LibraryStore

@Composable
internal fun FilmSettings(store: LibraryStore, close: () -> Unit) {
    val options = listOf(
        "inherit" to if (store.autoPlayback) R.string.inherit_on else R.string.inherit_off,
        "on" to R.string.film_on, "off" to R.string.film_off,
    )
    AlertDialog(onDismissRequest = close, title = { Text(stringResource(R.string.film_settings)) },
        text = {
            Column {
                Text(stringResource(R.string.film_auto))
                options.forEach { (mode, label) ->
                    Row(Modifier.fillMaxWidth().clickable {
                        store.change("captionPolicy", "id" to store.id, "mode" to mode)
                        close()
                    }.padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(store.captionPolicy == mode, null)
                        Text(stringResource(label), Modifier.padding(start = 12.dp))
                    }
                }
            }
        }, confirmButton = { TextButton(close) { Text(stringResource(R.string.cancel)) } })
}

@Composable
internal fun rememberStopCaptions(store: LibraryStore): () -> Unit {
    var prompt by remember(store.id, store.generating, store.captionActive) { mutableStateOf(false) }
    if (prompt) AlertDialog(onDismissRequest = { prompt = false },
        title = { Text(stringResource(R.string.stop_generation)) },
        text = {
            Column {
                TextButton({ prompt = false; store.cancel() }) { Text(stringResource(R.string.stop_once)) }
                TextButton({
                    prompt = false
                    store.cancel()
                    store.change("captionPolicy", "id" to store.id, "mode" to "off")
                }) { Text(stringResource(R.string.stop_video)) }
            }
        }, confirmButton = { TextButton({ prompt = false }) { Text(stringResource(R.string.cancel)) } })
    return {
        if (store.generating && store.captionActive && !store.downloadingPack) prompt = true
        else store.cancel()
    }
}
