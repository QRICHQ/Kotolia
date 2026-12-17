package com.siulyn.kotolia.browser

import android.net.Uri
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.lerp
import com.siulyn.kotolia.R

internal data class BrowserBarLayout(
    val width: Dp, val height: Dp, val compact: Boolean, val backButton: Boolean, val videoButton: Boolean, val tabsButton: Boolean,
)

/** Switch to the host before shrinking. Restore all buttons only once their full width is available. */
internal fun browserBarLayout(
    available: Dp, hostWidth: Dp, videoFound: Boolean, collapsed: Boolean, progress: Float,
): BrowserBarLayout {
    val full = minOf(available, 580.dp)
    val decoration = if (videoFound) 84.dp else 60.dp
    val small = minOf(full, (hostWidth + decoration).coerceIn(144.dp, 280.dp))
    val amount = progress.coerceIn(0f, 1f)
    val compact = collapsed || amount > 0f
    return BrowserBarLayout(
        lerp(full, small, amount).coerceIn(small, full), lerp(58.dp, 48.dp, amount), compact,
        !compact && full >= 324.dp, !compact && full >= 228.dp, !compact && full >= 276.dp,
    )
}

@Composable
private fun BrowserBar(
    modifier: Modifier, host: String, videoFound: Boolean, collapsed: Boolean,
    content: @Composable (BrowserBarLayout) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val amount by animateFloatAsState(if (collapsed) 1f else 0f, tween(180), label = "Browser controls")
    val measure = rememberTextMeasurer()
    val style = MaterialTheme.typography.labelLarge
    val density = LocalDensity.current
    val hostWidth = remember(host, measure, style, density) {
        with(density) { measure.measure(host, style, maxLines = 1).size.width.toDp() }
    }
    BoxWithConstraints(
        modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom))
            .padding(horizontal = 12.dp, vertical = 10.dp).semantics { testTagsAsResourceId = true },
        contentAlignment = Alignment.BottomCenter,
    ) {
        val layout = browserBarLayout(maxWidth, hostWidth, videoFound, collapsed, amount)
        Surface(
            Modifier.width(layout.width).testTag("browser.toolbar"),
            color = colors.surface.copy(alpha = .98f), shape = RoundedCornerShape(32.dp),
            border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = .5f)), shadowElevation = 8.dp,
        ) { content(layout) }
    }
}

@Composable
internal fun BrowserChrome(
    modifier: Modifier,
    url: String,
    compact: Boolean,
    progress: Int,
    saved: Boolean,
    canGoBack: Boolean,
    canGoForward: Boolean,
    videoFound: Boolean,
    tabCount: Int, overview: () -> Unit,
    downloadCount: Int, find: () -> Unit, share: () -> Unit, history: () -> Unit,
    openTab: (Int) -> Unit, downloads: () -> Unit, inlinePlayer: Boolean, togglePlayer: () -> Unit,
    blockAds: Boolean, toggleAds: () -> Unit,
    expand: () -> Unit,
    close: () -> Unit,
    back: () -> Unit,
    forward: () -> Unit,
    bookmark: () -> Unit,
    refresh: () -> Unit,
    showVideo: () -> Unit,
    engine: SearchEngine, address: (String, SearchEngine) -> Boolean,
) {
    var more by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf(false) }
    val host = remember(url) { Uri.parse(url).host.orEmpty() }
    val colors = MaterialTheme.colorScheme
    val collapsed = compact && !more && !editing
    val loading = progress in 1..99
    BrowserBar(modifier, host, videoFound, collapsed) { layout ->
        if (layout.compact) {
            Row(
                Modifier.fillMaxWidth().testTag("browser.compact")
                    .clickable(onClickLabel = stringResource(R.string.expand_browser), onClick = expand)
                    .heightIn(min = layout.height).padding(horizontal = 18.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (videoFound) Icon(Icons.Rounded.SmartDisplay, stringResource(R.string.videos_found),
                    Modifier.size(18.dp), tint = colors.primary)
                Text(host, Modifier.weight(1f, fill = false), maxLines = 1, overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.labelLarge)
                Icon(Icons.Rounded.ExpandLess, null, Modifier.size(18.dp))
            }
        } else Row(
            Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(close) { Icon(Icons.Rounded.Close, stringResource(R.string.close)) }
            if (canGoBack && layout.backButton) IconButton(back) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.go_back))
            }
            Surface(
                onClick = { editing = true },
                modifier = Modifier.weight(1f).testTag("browser.address"),
                color = colors.secondaryContainer.copy(alpha = .54f),
                shape = RoundedCornerShape(26.dp),
            ) {
                Box(Modifier.heightIn(min = 48.dp), contentAlignment = Alignment.Center) {
                    Text(host, Modifier.padding(horizontal = 12.dp), maxLines = 1,
                        overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
                    if (loading) LinearProgressIndicator(
                        progress = { progress / 100f },
                        modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(2.dp),
                    )
                }
            }
            if (layout.videoButton) IconButton(showVideo) {
                BadgedBox(badge = { if (videoFound) Badge(containerColor = colors.primary) }) {
                    Icon(Icons.Rounded.SmartDisplay,
                        stringResource(if (videoFound) R.string.videos_found else R.string.web_video),
                        tint = if (videoFound) colors.primary else colors.onSurfaceVariant)
                }
            }
            val tabsLabel = stringResource(R.string.browser_tabs)
            if (layout.tabsButton) IconButton(overview, Modifier.testTag("browser.tabs")) {
                Box(Modifier.size(24.dp).border(2.dp, colors.onSurfaceVariant, RoundedCornerShape(6.dp)),
                    contentAlignment = Alignment.Center) {
                    Text(if (tabCount > 99) "99+" else tabCount.toString(), style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.semantics { contentDescription = tabsLabel })
                }
            }
            Box {
                IconButton({ more = true }, Modifier.testTag("browser.more")) {
                    Icon(Icons.Rounded.MoreHoriz, stringResource(R.string.more))
                }
                DropdownMenu(more, { more = false }) {
                    if (!layout.tabsButton) DropdownMenuItem({ Text(tabsLabel) }, { more = false; overview() },
                        leadingIcon = { Icon(Icons.Rounded.Tab, null) })
                    DropdownMenuItem({ Text(stringResource(R.string.explore)) }, { more = false; openTab(0) },
                        leadingIcon = { Icon(Icons.Rounded.Public, null) })
                    DropdownMenuItem({ Text(stringResource(R.string.library)) }, { more = false; openTab(1) },
                        leadingIcon = { Icon(Icons.Rounded.VideoLibrary, null) })
                    DropdownMenuItem({ Text(stringResource(R.string.settings)) }, { more = false; openTab(2) },
                        leadingIcon = { Icon(Icons.Rounded.Settings, null) })
                    HorizontalDivider()
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.downloads)) },
                        leadingIcon = { Icon(Icons.Rounded.Download, null) },
                        trailingIcon = { if (downloadCount > 0) Text(downloadCount.toString()) },
                        onClick = { more = false; downloads() },
                    )
                    DropdownMenuItem({ Text(stringResource(R.string.recent_pages)) }, { more = false; history() },
                        leadingIcon = { Icon(Icons.Rounded.History, null) })
                    HorizontalDivider()
                    DropdownMenuItem(
                        text = { Text(stringResource(if (saved) R.string.remove_bookmark else R.string.bookmark_page)) },
                        leadingIcon = { Icon(if (saved) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder, null) },
                        onClick = { more = false; bookmark() },
                    )
                    DropdownMenuItem({ Text(stringResource(R.string.find_on_page)) }, { more = false; find() },
                        leadingIcon = { Icon(Icons.Rounded.Search, null) })
                    DropdownMenuItem({ Text(stringResource(R.string.share_page)) }, { more = false; share() },
                        leadingIcon = { Icon(Icons.Rounded.Share, null) })
                    if (!layout.videoButton) DropdownMenuItem(
                        text = { Text(stringResource(if (videoFound) R.string.videos_found else R.string.web_video)) },
                        leadingIcon = { Icon(Icons.Rounded.SmartDisplay, null) },
                        onClick = { more = false; showVideo() },
                    )
                    if (canGoBack && !layout.backButton) DropdownMenuItem(
                        text = { Text(stringResource(R.string.go_back)) },
                        leadingIcon = { Icon(Icons.AutoMirrored.Rounded.ArrowBack, null) },
                        onClick = { more = false; back() },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(if (loading) R.string.stop_loading else R.string.reload_page)) },
                        leadingIcon = { Icon(if (loading) Icons.Rounded.Close else Icons.Rounded.Refresh, null) },
                        onClick = { more = false; refresh() },
                    )
                    if (canGoForward) DropdownMenuItem(
                        text = { Text(stringResource(R.string.go_forward)) },
                        leadingIcon = { Icon(Icons.AutoMirrored.Rounded.ArrowForward, null) },
                        onClick = { more = false; forward() },
                    )
                    HorizontalDivider()
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.inline_player)) },
                        leadingIcon = { Icon(Icons.Rounded.SmartDisplay, null) },
                        trailingIcon = { Switch(checked = inlinePlayer, onCheckedChange = null) },
                        onClick = { togglePlayer(); more = false },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.block_ads)) },
                        leadingIcon = { Icon(Icons.Rounded.Shield, null) },
                        trailingIcon = { Switch(checked = blockAds, onCheckedChange = null) },
                        onClick = { toggleAds(); more = false },
                    )
                }
            }
        }
    }
    if (editing) AddressDialog(url, engine, { editing = false }, address)
}

@Composable
private fun AddressDialog(url: String, initial: SearchEngine, close: () -> Unit, navigate: (String, SearchEngine) -> Boolean) {
    var engine by remember { mutableStateOf(initial) }
    var value by remember { mutableStateOf(TextFieldValue(url, selection = TextRange(0, url.length))) }
    var invalid by remember { mutableStateOf(false) }
    val focus = remember { FocusRequester() }
    fun open() {
        if (navigate(value.text, engine)) close() else invalid = true
    }
    AlertDialog(
        onDismissRequest = close,
        title = { Text(stringResource(R.string.edit_address)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                OutlinedTextField(
                    value, { value = it; invalid = false },
                    Modifier.fillMaxWidth().focusRequester(focus),
                    singleLine = true, isError = invalid,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text, imeAction = ImeAction.Go),
                    keyboardActions = KeyboardActions(onGo = { open() }),
                    leadingIcon = { EngineMenu(engine) { engine = it } },
                    placeholder = { Text(stringResource(R.string.explore_search)) },
                    trailingIcon = {
                        if (value.text.isNotEmpty()) IconButton({ value = TextFieldValue(); invalid = false }) {
                            Icon(Icons.Rounded.Close, stringResource(R.string.clear))
                        }
                    },
                )
                if (invalid) Text(stringResource(R.string.enter_a_valid_url), color = MaterialTheme.colorScheme.error)
            }
        },
        confirmButton = {
            TextButton(::open, enabled = value.text.isNotBlank()) { Text(stringResource(R.string.go)) }
        },
        dismissButton = { TextButton(close) { Text(stringResource(R.string.cancel)) } },
    )
    LaunchedEffect(focus) { focus.requestFocus() }
}
