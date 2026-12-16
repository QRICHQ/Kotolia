package com.siulyn.kotolia.playback

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.siulyn.kotolia.R
import com.siulyn.kotolia.shared.SpeedDialog
import com.siulyn.kotolia.shared.speedLabel
import com.siulyn.kotolia.subtitles.subtitleDisplayOptions
import kotlin.math.roundToInt

@Composable
internal fun PlayerDrawer(
    options: PlayerOptions, modifier: Modifier, actions: @Composable () -> Unit, cover: (() -> Unit)?, episodes: @Composable () -> Unit,
) {
    val close = { options.drawer = false }
    BackHandler(options.drawer, close)
    BoxWithConstraints(modifier) {
        val title = stringResource(R.string.player_options)
        val width = minOf(354.dp, maxWidth * .9f)
        if (options.drawer) Box(
            Modifier.matchParentSize().background(Color.Black.copy(.38f))
                .clickable(onClickLabel = stringResource(R.string.close), onClick = close),
        )
        AnimatedVisibility(
            visible = options.drawer, modifier = Modifier.align(Alignment.CenterEnd),
            enter = slideInHorizontally { it }, exit = slideOutHorizontally { it },
        ) {
            Surface(
                Modifier.width(width).fillMaxHeight().semantics { paneTitle = title }.testTag("player.drawer"),
                shape = RoundedCornerShape(topStart = 24.dp, bottomStart = 24.dp),
                color = MaterialTheme.colorScheme.surface, shadowElevation = 5.dp,
            ) {
                Column {
                    Row(Modifier.padding(start = 20.dp, end = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                        if (options.fullscreen) actions()
                        IconButton(close) { Icon(Icons.Rounded.Close, stringResource(R.string.close)) }
                    }
                    HorizontalDivider()
                    Column(
                        Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 18.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        if (options.fullscreen) episodes()
                        SpeedSetting(options.speed, false) { options.speed = it }
                        SpeedSetting(options.holdSpeed, true, options::chooseHoldSpeed)
                        HorizontalDivider()
                        VideoSettings(options)
                        if (cover != null) TextButton({ close(); cover() }) { Text(stringResource(R.string.frame_cover)) }
                        HorizontalDivider()
                        SubtitleSettings(options)
                        Spacer(Modifier.height(10.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun SpeedSetting(rate: Float, hold: Boolean, choose: (Float) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable { open = true }
            .testTag(if (hold) "player.holdSpeed" else "player.speed"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(stringResource(if (hold) R.string.long_press_speed else R.string.playback_speed), Modifier.weight(1f))
        Text(speedLabel(rate), color = MaterialTheme.colorScheme.primary)
        Icon(Icons.Rounded.ChevronRight, null)
    }
    if (open) SpeedDialog(rate, hold, { open = false }, choose)
}

@Composable
private fun VideoSettings(options: PlayerOptions) {
    Text(stringResource(R.string.aspect_ratio), style = MaterialTheme.typography.titleSmall)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
        for ((fit, label) in listOf(
            VideoFit.Fit to stringResource(R.string.fit), VideoFit.Fill to stringResource(R.string.fill),
            VideoFit.Stretch to stringResource(R.string.stretch), VideoFit.Widescreen to "16:9", VideoFit.Standard to "4:3",
        )) FilterChip(options.fit == fit, { options.fit = fit }, { Text(label) })
    }
    val label = stringResource(R.string.zoom_amount, (options.zoom * 100).roundToInt())
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
        TextButton({ options.zoom = 1f }) { Text(stringResource(R.string.reset)) }
    }
    Slider(options.zoom, { options.zoom = it },
        Modifier.testTag("player.zoom").semantics { contentDescription = label }, valueRange = .5f..3f)
}

@Composable
private fun SubtitleSettings(options: PlayerOptions) {
    Text(stringResource(R.string.subtitle_display), style = MaterialTheme.typography.titleSmall)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
        for ((value, label) in subtitleDisplayOptions())
            FilterChip(options.mode == value, { options.display(value) }, { Text(label) })
    }
    Text(stringResource(R.string.subtitle_size), style = MaterialTheme.typography.titleSmall)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
        for ((font, label) in listOf(16 to R.string.standard, 20 to R.string.large, 24 to R.string.extra_large))
            FilterChip(options.font == font, { options.chooseFont(font) }, { Text(stringResource(label)) })
    }
    FilledTonalButton(options::adjustBox, Modifier.fillMaxWidth().testTag("player.adjust")) {
        Icon(Icons.Rounded.OpenWith, null)
        Spacer(Modifier.width(8.dp))
        Text(stringResource(R.string.adjust_subtitle_box))
    }
}
