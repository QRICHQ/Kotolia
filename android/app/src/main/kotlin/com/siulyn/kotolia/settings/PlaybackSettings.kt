package com.siulyn.kotolia.settings

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.edit
import com.siulyn.kotolia.R
import com.siulyn.kotolia.app.LibraryStore
import com.siulyn.kotolia.shared.Group
import com.siulyn.kotolia.shared.SpeedDialog
import com.siulyn.kotolia.shared.speedLabel

@Composable
private fun HoldSpeedPreference(store: LibraryStore) {
    var speed by remember { mutableFloatStateOf(store.holdSpeed) }
    var choosing by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().clickable { choosing = true }.padding(16.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(R.string.long_press_speed), Modifier.weight(1f))
        Text(speedLabel(speed), color = MaterialTheme.colorScheme.primary)
        Icon(Icons.Rounded.UnfoldMore, null)
    }
    if (choosing) SpeedDialog(speed, hold = true, close = { choosing = false }) { rate ->
        store.prefs.edit { putString("holdSpeed", rate.toString().removeSuffix(".0")) }
        speed = rate
    }
}

@Composable
internal fun PlaybackSettings(store: LibraryStore) {
    SettingsColumn {
        Group {
            BooleanPreference(store, "autoPlayNext", R.string.series_autoplay)
            BooleanPreference(store, "swipeToSeek", R.string.swipe_to_seek)
            BooleanPreference(store, "autoRotateFullscreen", R.string.auto_rotate_fullscreen, default = false)
        }
        Group {
            HoldSpeedPreference(store)
            SettingsFootnote(stringResource(R.string.hold_speed_hint))
        }
    }
}
