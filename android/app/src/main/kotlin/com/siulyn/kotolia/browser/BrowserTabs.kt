package com.siulyn.kotolia.browser

import android.content.SharedPreferences
import android.graphics.Bitmap
import android.graphics.Canvas
import android.net.Uri
import android.webkit.WebView
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.siulyn.kotolia.R
import org.json.JSONArray
import org.json.JSONObject

internal class WebTab(url: String, title: String = "") {
    var url by mutableStateOf(url)
    var title by mutableStateOf(title)
    val history = BrowserHistory()
    var preview by mutableStateOf<Bitmap?>(null)
    val name get() = title.ifBlank { Uri.parse(url).host ?: url }
}

internal class BrowserTabs(private val prefs: SharedPreferences) {
    var showOnHome by mutableStateOf(prefs.getBoolean("exploreTabs", true))
        private set
    var hidden by mutableStateOf(prefs.getStringSet("hiddenBookmarks", null).orEmpty().toSet())
        private set

    fun displayTabs(show: Boolean) {
        showOnHome = show
        prefs.edit().putBoolean("exploreTabs", show).apply()
    }

    fun hideShortcut(id: String, hide: Boolean) {
        hidden = if (hide) hidden + id else hidden - id
        prefs.edit().putStringSet("hiddenBookmarks", hidden).apply()
    }

    val pages = mutableStateListOf<WebTab>()
    var current by mutableStateOf<WebTab?>(null)
        private set
    private val previews = mutableListOf<WebTab>()

    init {
        val data = runCatching { JSONArray(prefs.getString("browserTabs", "[]")) }.getOrNull() ?: JSONArray()
        for (i in 0 until data.length()) {
            val item = data.optJSONObject(i) ?: continue
            val link = item.optString("url")
            if (valid(link)) pages.add(WebTab(link, item.optString("title")))
        }
    }

    private fun valid(link: String): Boolean {
        val uri = Uri.parse(link)
        return uri.scheme in setOf("https", "http") && uri.userInfo == null && !uri.host.isNullOrEmpty()
    }

    private fun save() {
        val data = JSONArray()
        pages.forEach { data.put(JSONObject().put("url", it.url).put("title", it.title)) }
        prefs.edit().putString("browserTabs", data.toString()).apply()
    }

    fun update(tab: WebTab, url: String, title: String) {
        if (tab !in pages || !valid(url) || tab.url == url && tab.title == title) return
        tab.url = url
        tab.title = title
        save()
    }

    fun open(url: String, background: Boolean = false) {
        if (!valid(url)) return
        val tab = WebTab(url)
        pages.add(0, tab)
        if (!background) current = tab
        save()
    }

    fun select(tab: WebTab?) {
        if (tab != null && tab !== current && pages.remove(tab)) {
            pages.add(0, tab)
            save()
        }
        current = tab
    }

    fun remove(tabs: Set<WebTab>) {
        pages.removeAll(tabs)
        previews.removeAll(tabs)
        if (current in tabs) current = pages.firstOrNull()
        save()
    }

    fun capture(tab: WebTab, web: WebView) {
        if (tab !in pages || web.width <= 0 || web.height <= 0) return
        previews.remove(tab)
        previews.add(tab)
        if (previews.size > 12) previews.removeAt(0).preview = null
        tab.preview = runCatching {
            Bitmap.createBitmap(400, 260, Bitmap.Config.RGB_565).also {
                val canvas = Canvas(it)
                val scale = 400f / web.width
                canvas.scale(scale, scale)
                canvas.translate(-web.scrollX.toFloat(), -web.scrollY.toFloat())
                web.draw(canvas)
            }
        }.getOrNull()
    }
}

@Composable
private fun TabCard(tab: WebTab, modifier: Modifier, open: () -> Unit, action: (@Composable () -> Unit)? = null) {
    Card(onClick = open, modifier = modifier) {
        Row(Modifier.padding(start = 10.dp).height(48.dp), verticalAlignment = Alignment.CenterVertically) {
            SiteIcon(tab.url) { Icon(Icons.Rounded.Language, null) }
            Text(tab.name, Modifier.weight(1f).padding(horizontal = 6.dp), maxLines = 1,
                overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelMedium)
            action?.invoke()
        }
        Box(Modifier.fillMaxWidth().aspectRatio(1.6f).background(MaterialTheme.colorScheme.surface),
            contentAlignment = Alignment.Center) {
            val image = tab.preview
            if (image != null) Image(image.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            else Text(Uri.parse(tab.url).host.orEmpty(), Modifier.padding(8.dp), maxLines = 1,
                overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
internal fun TabShortcuts(tabs: BrowserTabs) {
    var show by remember { mutableStateOf(false) }
    if (tabs.pages.isEmpty()) return
    TextButton({ show = true }, Modifier.padding(top = 12.dp)) {
        Text(stringResource(R.string.browser_tabs) + " · " + tabs.pages.size)
        Icon(Icons.Rounded.ChevronRight, null)
    }
    Row(Modifier.widthIn(max = 440.dp).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        tabs.pages.take(2).forEach { TabCard(it, Modifier.weight(1f), { tabs.select(it) }) }
        if (tabs.pages.size == 1) Spacer(Modifier.weight(1f))
    }
    if (show) TabSwitcher(tabs) { show = false }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TabSwitcher(tabs: BrowserTabs, close: () -> Unit) {
    var selecting by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf(emptySet<WebTab>()) }
    var confirm by remember { mutableStateOf(false) }
    fun toggle(t: WebTab) { selected = if (t in selected) selected - t else selected + t }
    ModalBottomSheet(onDismissRequest = close, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().fillMaxHeight(.92f).padding(horizontal = 16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.browser_tabs) + " · " + tabs.pages.size, Modifier.weight(1f),
                    style = MaterialTheme.typography.titleLarge)
                TextButton({ selecting = !selecting; selected = emptySet() }) {
                    Text(stringResource(if (selecting) R.string.cancel else R.string.tab_select))
                }
                IconButton(close) { Icon(Icons.Rounded.Close, stringResource(R.string.close)) }
            }
            LazyVerticalGrid(GridCells.Adaptive(144.dp), Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                items(tabs.pages) { tab ->
                    TabCard(tab, if (tabs.current === tab) Modifier.border(2.dp, MaterialTheme.colorScheme.primary,
                        MaterialTheme.shapes.medium) else Modifier, {
                        if (selecting) toggle(tab) else { close(); tabs.select(tab) }
                    }) {
                        if (selecting) Checkbox(tab in selected, { toggle(tab) })
                        else IconButton({ tabs.remove(setOf(tab)); if (tabs.pages.isEmpty()) close() }) {
                            Icon(Icons.Rounded.Close, stringResource(R.string.tab_closed))
                        }
                    }
                }
            }
            Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                TextButton({
                    if (selecting) { tabs.remove(selected); close() } else confirm = true
                }, enabled = !selecting || selected.isNotEmpty()) {
                    Text(stringResource(if (selecting) R.string.close_selected_tabs else R.string.close_tabs))
                }
                FilledTonalButton({ close(); tabs.select(null) }) {
                    Icon(Icons.Rounded.Add, null)
                    Text(stringResource(R.string.new_tab))
                }
            }
        }
    }
    if (confirm) AlertDialog({ confirm = false }, title = { Text(stringResource(R.string.confirm_tabs)) },
        confirmButton = { TextButton({ tabs.remove(tabs.pages.toSet()); close() }) { Text(stringResource(R.string.close)) } },
        dismissButton = { TextButton({ confirm = false }) { Text(stringResource(R.string.cancel)) } })
}
