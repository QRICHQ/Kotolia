@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.siulyn.kotolia.browser

import android.content.ClipData
import android.content.ClipboardManager
import android.net.Uri
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.siulyn.kotolia.R
import com.siulyn.kotolia.core.list
import com.siulyn.kotolia.core.s
import com.siulyn.kotolia.shared.SpeedDialog

@Composable
internal fun WebVideoDialog(
    media: WebMedia,
    downloading: String?,
    control: (String, Float?) -> Unit,
    open: (link: String, play: Boolean) -> Unit,
    actions: @Composable () -> Unit,
    close: () -> Unit,
) {
    val context = LocalContext.current
    val info = media.info
    val metadata = info.list("videos").associateBy { it.s("url") }
    val subtitles = if (media.blocked) emptyList() else info.list("subtitles")
    val source = info.s("source")
    var choosingSpeed by remember { mutableStateOf(false) }
    if (choosingSpeed) {
        SpeedDialog(info.optDouble("rate", 1.0).toFloat(), close = { choosingSpeed = false }) {
            control("speed", it)
        }
    }
    AlertDialog(
        onDismissRequest = close,
        title = { Text(stringResource(R.string.web_video)) },
        text = {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (info.optBoolean("player")) item {
                    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                        IconButton({ control("back", null) }) {
                            Icon(Icons.Rounded.Replay10, stringResource(R.string.back_10_seconds))
                        }
                        IconButton({ control("play", null) }) {
                            Icon(if (info.optBoolean("playing")) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                stringResource(R.string.play_or_pause))
                        }
                        IconButton({ control("forward", null) }) {
                            Icon(Icons.Rounded.Forward10, stringResource(R.string.forward_10_seconds))
                        }
                        val tracks = info.optInt("tracks") > 0
                        IconButton({
                            control("cc", null)
                        }, enabled = tracks) {
                            Icon(if (info.optBoolean("captions")) Icons.Rounded.ClosedCaption else Icons.Rounded.ClosedCaptionDisabled,
                                stringResource(R.string.web_subtitles))
                        }
                        IconButton({ control("fullscreen", null); close() }) {
                            Icon(Icons.Rounded.Fullscreen, stringResource(R.string.full_screen))
                        }
                    }
                    FlowRow {
                        TextButton({ choosingSpeed = true }) { Text(stringResource(R.string.web_speed, info.s("rate"))) }
                        TextButton({ control("fit", null) }) {
                            Text(stringResource(when (info.s("fit")) {
                                "cover" -> R.string.fill
                                "fill" -> R.string.stretch
                                else -> R.string.fit_to_screen
                            }))
                        }
                    }
                }
                item { actions() }
                if (info.optBoolean("error")) item { Text(stringResource(R.string.script_failure)) }
                item {
                    Text(stringResource(when {
                        media.blocked -> R.string.protected_video
                        media.links.isEmpty() -> R.string.no_video_link
                        else -> R.string.web_video
                    }))
                }
                if (subtitles.isNotEmpty()) item { Text(stringResource(R.string.web_subtitles)) }
                items(subtitles) { track ->
                    val uri = Uri.parse(track.s("url"))
                    Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                        Text(listOf(track.s("language"), track.s("format").uppercase(), track.s("title"),
                            uri.host.orEmpty(), uri.lastPathSegment.orEmpty()).filter(String::isNotBlank).joinToString(" · "),
                            Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis)
                        TextButton({
                            context.getSystemService(ClipboardManager::class.java)
                                ?.setPrimaryClip(ClipData.newPlainText("URL", uri.toString()))
                        }) { Text(stringResource(R.string.copy)) }
                    }
                }
                items(media.links.sortedByDescending { it == source }) { link ->
                    val uri = Uri.parse(link)
                    val meta = metadata[link]
                    Text(
                        (if (link == source) stringResource(R.string.current_prefix) else "") +
                            listOfNotNull(meta?.s("quality"), meta?.s("title"), uri.host, uri.lastPathSegment).filter(String::isNotBlank).joinToString(" · "),
                        style = MaterialTheme.typography.labelMedium, maxLines = 2, overflow = TextOverflow.Ellipsis,
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilledTonalButton({ open(link, true) }) { Text(stringResource(R.string.play)) }
                        if (!uri.path.orEmpty().endsWith(".flv", true)) TextButton(
                            { open(link, false) }, enabled = downloading != link,
                        ) { Text(stringResource(R.string.download)) }
                    }
                }
            }
        },
        confirmButton = { TextButton(close) { Text(stringResource(R.string.close)) } },
    )
}
