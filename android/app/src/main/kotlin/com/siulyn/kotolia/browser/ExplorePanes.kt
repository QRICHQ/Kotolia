package com.siulyn.kotolia.browser

import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.window.layout.FoldingFeature
import androidx.window.layout.WindowInfoTracker

/** Reserve the physical hinge only when both sides are really visible. */
@Composable
internal fun ExplorePanes(
    address: @Composable (inlineShortcuts: Boolean) -> Unit,
    showAddress: Boolean,
    collection: @Composable () -> Unit,
) {
    val activity = LocalActivity.current
    val fold = if (activity == null) null else {
        val info by remember(activity) {
            WindowInfoTracker.getOrCreate(activity).windowLayoutInfo(activity)
        }.collectAsState(null)
        info?.displayFeatures?.filterIsInstance<FoldingFeature>()?.firstOrNull {
            it.isSeparating || it.occlusionType == FoldingFeature.OcclusionType.FULL
        }
    }
    var origin by remember { mutableStateOf(Offset.Zero) }
    BoxWithConstraints(Modifier.fillMaxSize().onGloballyPositioned { origin = it.positionInWindow() },
        contentAlignment = Alignment.Center) {
        val density = LocalDensity.current
        if (fold != null) {
            val hinge = fold.bounds
            if (fold.orientation == FoldingFeature.Orientation.VERTICAL) {
                val left = with(density) { (hinge.left - origin.x).toDp() } - 8.dp
                val right = maxWidth - with(density) { (hinge.right - origin.x).toDp() } - 8.dp
                if (left >= 248.dp && right >= 200.dp) {
                    Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Box(Modifier.width(left).fillMaxHeight(), contentAlignment = Alignment.Center) { address(false) }
                        Box(Modifier.width(right).fillMaxHeight(), contentAlignment = Alignment.Center) { collection() }
                    }
                    return@BoxWithConstraints
                }
            } else {
                val top = with(density) { (hinge.top - origin.y).toDp() } - 8.dp
                val bottom = maxHeight - with(density) { (hinge.bottom - origin.y).toDp() } - 8.dp
                if (top >= 120.dp && bottom >= 150.dp) {
                    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.SpaceBetween) {
                        Box(Modifier.height(top).fillMaxWidth(), contentAlignment = Alignment.Center) { address(false) }
                        Box(Modifier.height(bottom).fillMaxWidth(), contentAlignment = Alignment.Center) { collection() }
                    }
                    return@BoxWithConstraints
                }
            }
        }
        if (showAddress) address(true) else collection()
    }
}
