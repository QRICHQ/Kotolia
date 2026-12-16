package com.siulyn.kotolia.settings

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.Role
import com.siulyn.kotolia.R
import com.siulyn.kotolia.app.LibraryStore
import com.siulyn.kotolia.shared.Group
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun UpdateCheck(store: LibraryStore) {
    val context = LocalContext.current
    val installed = remember { context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty() }
    var prereleases by remember { mutableStateOf(store.prefs.getBoolean("includePrereleases", false)) }
    val scope = rememberCoroutineScope()
    var checking by remember { mutableStateOf(false) }
    var available by rememberSaveable { mutableStateOf<String?>(null) }

    fun checkRelease() {
        if (checking) return
        checking = true
        scope.launch {
            try {
                val release = withContext(Dispatchers.IO) { AndroidRelease.check(installed, prereleases) }
                if (release != null) available = release.version
                else store.note = store.message(R.string.app_up_to_date)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                store.note = store.message(R.string.app_update_failed)
            } finally {
                checking = false
            }
        }
    }

    val toggleLabel = stringResource(R.string.app_include_prereleases)
    Group {
        Row(
            Modifier.fillMaxWidth().clickable(enabled = !checking, onClick = ::checkRelease).padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Icon(Icons.Rounded.SystemUpdate, null, tint = MaterialTheme.colorScheme.primary)
            Column(Modifier.weight(1f)) {
                Text(stringResource(if (checking) R.string.app_checking else R.string.app_check_update))
                Text(stringResource(R.string.app_installed_version, installed), style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (checking) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
        }
        HorizontalDivider()
        ListItem(
            modifier = Modifier.toggleable(prereleases, enabled = !checking, role = Role.Switch) {
                prereleases = it
                store.prefs.edit().putBoolean("includePrereleases", it).apply()
            },
            headlineContent = { Text(toggleLabel) },
            supportingContent = { Text(stringResource(R.string.app_prerelease_info)) },
            trailingContent = { Switch(checked = prereleases, onCheckedChange = null, enabled = !checking) },
        )
    }
    available?.let { version ->
        AlertDialog(
            onDismissRequest = { available = null },
            title = { Text(stringResource(R.string.app_update_available, version)) },
            text = { Text(stringResource(R.string.app_update_detail, installed)) },
            dismissButton = { TextButton({ available = null }) { Text(stringResource(R.string.cancel)) } },
            confirmButton = {
                TextButton({
                    available = null
                    try {
                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(AndroidRelease(version).page)))
                    } catch (_: RuntimeException) {
                        store.note = store.message(R.string.app_release_open_failed)
                    }
                }) { Text(stringResource(R.string.app_view_release)) }
            },
        )
    }
}
