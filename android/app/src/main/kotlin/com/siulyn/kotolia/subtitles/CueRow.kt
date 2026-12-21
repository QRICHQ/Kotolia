package com.siulyn.kotolia.subtitles

import android.content.ClipData
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.siulyn.kotolia.R
import com.siulyn.kotolia.app.LibraryStore
import com.siulyn.kotolia.core.RowData
import com.siulyn.kotolia.core.s
import com.siulyn.kotolia.models.supportsTranslation
import com.siulyn.kotolia.shared.clock
import kotlinx.coroutines.launch
import com.siulyn.kotolia.shared.PopMenu
import com.siulyn.kotolia.shared.PopMenuItem

@Composable
internal fun CueRow(
    store: LibraryStore, row: RowData, offset: Long, current: Boolean, canSeek: Boolean,
    seek: (Long) -> Unit, onMenu: (Boolean) -> Unit, action: (Int) -> Unit,
) {
    val timeMs = (row.optLong("start") + offset).coerceAtLeast(0)
    val time = clock(timeMs)
    val speaker = store.coreLabel(row.s("speaker"))
    val translated = row.s("translation")
    val source = row.s("text")
    val colors = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = if (current) colors.secondaryContainer else colors.surface,
        contentColor = if (current) colors.onSecondaryContainer else colors.onSurface,
    ) {
        Row(Modifier.semantics { selected = current }, verticalAlignment = Alignment.CenterVertically) {
            Column(
                Modifier.weight(1f).clickable(enabled = canSeek, onClickLabel = stringResource(R.string.seek_to_line)) {
                    seek(timeMs)
                }.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Text(
                    time + (if (speaker.isNotEmpty()) "  $speaker" else "") +
                        (if (row.optInt("overlap") == 1) stringResource(R.string.overlap_suffix) else ""),
                    style = MaterialTheme.typography.labelMedium,
                    color = if (current) colors.onSecondaryContainer else colors.primary,
                )
                if (translated.isNotBlank() && translated != source)
                    Text(translated, fontWeight = FontWeight.SemiBold)
                Text(source)
            }
            Box {
                var menu by remember { mutableStateOf(false) }
                val clipboard = LocalClipboard.current
                val scope = rememberCoroutineScope()
                fun show(open: Boolean) { menu = open; onMenu(open) }
                IconButton({ show(true) }, Modifier.testTag("subtitle.cueMenu")) {
                    Icon(Icons.Rounded.MoreHoriz, stringResource(R.string.cue_actions, "$time $speaker ${source.take(32)}"))
                }
                PopMenu(menu, { show(false) }) {
                    val entries = buildList {
                        add(R.string.edit_subtitle)
                        add(R.string.copy_source)
                        if (translated.isNotBlank()) add(R.string.copy_translation)
                        if (canSeek && store.playbackDuration > 0) add(R.string.regenerate_line)
                        if (store.supportsTranslation) add(R.string.retranslate_line)
                        if (row.optInt("canUndo") == 1) add(R.string.undo_translation)
                        if (translated.isNotBlank()) add(R.string.clear_line)
                    }
                    for (item in entries) {
                        val copy = item == R.string.copy_source || item == R.string.copy_translation
                        val label = stringResource(item)
                        PopMenuItem(
                            text = { Text(label) },
                            enabled = copy || store.canEditStudio,
                            onClick = {
                                show(false)
                                if (copy) {
                                    val text = if (item == R.string.copy_source) source else translated
                                    scope.launch {
                                        clipboard.setClipEntry(ClipEntry(ClipData.newPlainText(label, text)))
                                        if (android.os.Build.VERSION.SDK_INT < 33) store.note = store.message(R.string.copied)
                                    }
                                } else action(item)
                            },
                        )
                    }
                }
            }
        }
    }
}
