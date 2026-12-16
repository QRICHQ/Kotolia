package com.siulyn.kotolia.library

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.siulyn.kotolia.R
import com.siulyn.kotolia.shared.KotoliaLogo

@Composable
internal fun EmptyLibraryFilter(folder: String, showAll: () -> Unit) {
    val (title, icon, hint) = when (folder) {
        "favorites" -> Triple(R.string.no_favorites_yet, Icons.Rounded.Star, R.string.library_star_hint)
        "" -> Triple(R.string.no_unfiled_videos, Icons.Rounded.Inbox, null)
        else -> Triple(R.string.folder_is_empty, Icons.Rounded.Folder, R.string.move_to_folder_hint)
    }
    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        val showIcon = maxHeight >= 280.dp
        Column(
            Modifier.widthIn(max = 420.dp).verticalScroll(rememberScrollState()).padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (showIcon) {
                val tint = MaterialTheme.colorScheme.primary
                Icon(icon, null, Modifier.size(80.dp).background(tint.copy(alpha = .1f), CircleShape).padding(20.dp),
                    tint = tint)
            }
            Text(stringResource(title), style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
            if (hint != null) Text(stringResource(hint), style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
            FilledTonalButton(showAll, Modifier.padding(top = 8.dp).heightIn(min = 48.dp)) {
                Text(stringResource(R.string.view_all_videos))
            }
        }
    }
}

@Composable
internal fun Home(open: () -> Unit, explore: () -> Unit) {
    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        val logoHeight = minOf(116.dp, maxHeight - 268.dp)
        Column(
            Modifier.widthIn(max = 420.dp).verticalScroll(rememberScrollState()).padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (logoHeight >= 60.dp) {
                KotoliaLogo(Modifier.padding(bottom = 6.dp).height(logoHeight))
            }
            Text(stringResource(R.string.no_videos_yet), style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
            Text(stringResource(R.string.open_video_hint), style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
            Spacer(Modifier.height(4.dp))
            Button(onClick = open, modifier = Modifier.heightIn(min = 52.dp).widthIn(min = 188.dp)) {
                Icon(Icons.Rounded.VideoFile, null)
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.open_video))
            }
            TextButton(explore) {
                Icon(Icons.Rounded.Link, null)
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.open_link))
            }
        }
    }
}
