package com.siulyn.kotolia.shared

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.siulyn.kotolia.R
import com.siulyn.kotolia.core.RowData
import com.siulyn.kotolia.core.s

internal data class CollectionChoice(val id: String, val title: String, val icon: ImageVector)

@Composable
internal fun CollectionFilters(
    choices: List<CollectionChoice>,
    selectedId: String,
    choose: (String) -> Unit,
    counts: Map<String, Int> = emptyMap(),
    side: Boolean = false,
    folderActions: (@Composable () -> Unit)? = null,
) {
    val current = choices.firstOrNull { it.id == selectedId } ?: choices.first()
    if (side) {
        LazyColumn(
            Modifier.width(254.dp).fillMaxHeight(),
            contentPadding = PaddingValues(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            items(choices, key = { it.id }) { choice ->
                val active = choice.id == selectedId
                Surface(
                    onClick = { choose(choice.id) },
                    modifier = Modifier.fillMaxWidth().semantics { selected = active },
                    color = if (active) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surface,
                    shape = RoundedCornerShape(14.dp),
                ) {
                    Row(
                        Modifier.heightIn(min = 52.dp).padding(start = 12.dp, end = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(choice.icon, null, tint = MaterialTheme.colorScheme.primary)
                        Text(choice.title, Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis)
                        if (active && folderActions != null) folderActions()
                        else counts[choice.id]?.let { Text(it.toString(), Modifier.padding(end = 10.dp)) }
                    }
                }
            }
        }
    } else {
        var menu by remember { mutableStateOf(false) }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) {
                Surface(
                    onClick = { menu = true },
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    shape = RoundedCornerShape(22.dp),
                ) {
                    Row(
                        Modifier.heightIn(min = 48.dp).padding(horizontal = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(current.icon, null, Modifier.size(20.dp))
                        Text(current.title, Modifier.weight(1f, fill = false), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Icon(Icons.Rounded.ArrowDropDown, stringResource(R.string.choose_folder))
                    }
                }
                DropdownMenu(menu, { menu = false }) {
                    choices.forEach { choice ->
                        val active = choice.id == selectedId
                        DropdownMenuItem(
                            modifier = Modifier.semantics { selected = active },
                            text = { Text(choice.title, maxLines = 2, overflow = TextOverflow.Ellipsis) },
                            leadingIcon = { Icon(choice.icon, null) },
                            trailingIcon = {
                                if (active) Icon(Icons.Rounded.Check, null)
                                else counts[choice.id]?.let { Text(it.toString()) }
                            },
                            onClick = {
                                menu = false
                                choose(choice.id)
                            },
                        )
                    }
                }
            }
            if (selectedId != "all") TextButton({ choose("all") }) {
                Text(choices.first().title)
            }
            folderActions?.invoke()
        }
    }
}

@Composable
internal fun FolderActions(rename: () -> Unit, remove: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton({ open = true }) { Icon(Icons.Rounded.MoreHoriz, stringResource(R.string.folder_options)) }
        DropdownMenu(open, { open = false }) {
            DropdownMenuItem({ Text(stringResource(R.string.rename)) }, { open = false; rename() })
            DropdownMenuItem(
                { Text(stringResource(R.string.delete_folder), color = MaterialTheme.colorScheme.error) },
                { open = false; remove() },
            )
        }
    }
}

@Composable
internal fun EditFolder(folder: RowData, newTitle: String, close: () -> Unit, save: (String) -> Unit) {
    var name by rememberSaveable(folder.s("id")) { mutableStateOf(folder.s("title")) }
    AlertDialog(
        onDismissRequest = close,
        title = { Text(if (folder.s("id").isEmpty()) newTitle else stringResource(R.string.rename)) },
        text = {
            OutlinedTextField(
                name, { if (it.length <= 40) name = it }, singleLine = true,
                label = { Text(stringResource(R.string.folder_name)) },
            )
        },
        confirmButton = {
            TextButton({
                save(name.trim())
                close()
            }, enabled = name.isNotBlank()) { Text(stringResource(R.string.save)) }
        },
        dismissButton = { TextButton(close) { Text(stringResource(R.string.cancel)) } },
    )
}
