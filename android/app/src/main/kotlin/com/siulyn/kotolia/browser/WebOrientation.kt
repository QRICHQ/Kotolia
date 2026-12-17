package com.siulyn.kotolia.browser

import android.content.pm.ActivityInfo
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.ScreenLockRotation
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.siulyn.kotolia.R
import com.siulyn.kotolia.app.LibraryStore
import com.siulyn.kotolia.playback.*

@Composable
internal fun WebOrientation(store: LibraryStore, media: WebMedia) {
    val activity = LocalActivity.current ?: return
    val options = remember(media) { PlayerOptions(store.prefs, store.holdSpeed) }
    val original = remember(activity) { activity.requestedOrientation }
    val available = playerFold() == null && !remember(LocalConfiguration.current) { activity.isInMultiWindowMode }
    val shape = VideoShape.from(media.info.optInt("videoWidth"), media.info.optInt("videoHeight"), 1f)
    DisposableEffect(activity) {
        onDispose { activity.requestedOrientation = original }
    }
    LaunchedEffect(available, shape, options.direction, options.rotationLocked) {
        val direction = when {
            !available -> original
            options.rotationLocked -> ActivityInfo.SCREEN_ORIENTATION_LOCKED
            options.direction == ScreenDirection.System -> original
            options.direction == ScreenDirection.Landscape -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            options.direction == ScreenDirection.Portrait -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
            shape == VideoShape.Landscape -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            shape == VideoShape.Portrait -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
            else -> original
        }
        if (activity.requestedOrientation != direction) activity.requestedOrientation = direction
    }
    if (available && (media.info.optInt("visibleControls") == 1 || options.directionMenu)) {
        Row(Modifier.displayCutoutPadding().padding(start = 50.dp)) {
            DirectionMenu(options) {}
            IconButton({ options.rotationLocked = !options.rotationLocked }) {
                Icon(if (options.rotationLocked) Icons.Rounded.ScreenLockRotation else Icons.Rounded.LockOpen,
                    stringResource(if (options.rotationLocked) R.string.unlock_rotation else R.string.lock_rotation),
                    tint = Color.White)
            }
        }
    }
}
