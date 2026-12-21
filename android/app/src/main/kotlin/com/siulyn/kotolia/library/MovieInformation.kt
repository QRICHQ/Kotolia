package com.siulyn.kotolia.library

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.siulyn.kotolia.R
import com.siulyn.kotolia.app.LibraryStore
import com.siulyn.kotolia.core.*
import com.siulyn.kotolia.shared.clock
import kotlinx.coroutines.CancellationException

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun MovieInformation(store: LibraryStore, server: MediaServer, item: RowData, dismiss: () -> Unit, close: () -> Unit) {
    val existing = store.media.firstOrNull { it.s("url") == item.s("Source") }
    val duration = existing?.optLong("duration") ?: 0L
    val position = existing?.optLong("position") ?: 0L
    val resume = position in 1 until duration
    var poster by remember(item) { mutableStateOf<android.graphics.Bitmap?>(null) }
    LaunchedEffect(item) {
        if (item.s("Poster").isNotEmpty()) try { poster = RemoteMedia.poster(server, item.s("Poster")) }
        catch (e: CancellationException) { throw e }
        catch (_: Exception) { /* The media and actions remain accessible without a poster. */ }
    }
    ModalBottomSheet(onDismissRequest = dismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)) {
            val image = poster
            Box(Modifier.fillMaxWidth().height(if (image != null) 308.dp else 120.dp)
                .clip(RoundedCornerShape(20.dp)).background(Brush.linearGradient(listOf(
                    MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.secondaryContainer))),
                contentAlignment = Alignment.Center) {
                if (image != null) Image(image.asImageBitmap(), null,
                    Modifier.height(258.dp).clip(RoundedCornerShape(12.dp)))
                else Icon(Icons.Rounded.LocalMovies, null, Modifier.size(42.dp))
            }
            Text(item.s("Title"), style = MaterialTheme.typography.headlineMedium)
            if (item.s("Detail").isNotEmpty()) Text(item.s("Detail"), color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (resume) {
                LinearProgressIndicator(progress = { position.toFloat() / duration }, Modifier.fillMaxWidth())
                Text(clock(position) + " / " + clock(duration), style = MaterialTheme.typography.labelSmall)
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Button({ close(); store.openRemote(item, image) }, Modifier.weight(1f).heightIn(min = 48.dp)) {
                    Icon(Icons.Rounded.PlayArrow, null)
                    Text(stringResource(if (resume) R.string.nas_resume else R.string.play))
                }
                if (existing?.s("kind") != "downloaded") FilledTonalIconButton({
                    close(); store.openRemote(item, image, download = true)
                }) { Icon(Icons.Rounded.Download, stringResource(R.string.download)) }
            }
            if (item.s("Overview").isNotEmpty()) Text(item.s("Overview"), style = MaterialTheme.typography.bodyLarge)
            Spacer(Modifier.height(18.dp))
        }
    }
}
