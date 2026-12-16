package com.siulyn.kotolia.settings

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.CreateDocument
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.siulyn.kotolia.R
import com.siulyn.kotolia.app.LibraryStore
import com.siulyn.kotolia.diagnostics.Diagnostics
import com.siulyn.kotolia.shared.Group
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
internal fun DiagnosticExport(store: LibraryStore) {
    val save = rememberLauncherForActivityResult(CreateDocument("text/plain")) { destination ->
        if (destination == null) return@rememberLauncherForActivityResult
        store.launch {
            try {
                Diagnostics.event("diagnostics.export")
                val report = Diagnostics.snapshot(store.app)
                withContext(Dispatchers.IO) {
                    checkNotNull(store.app.contentResolver.openOutputStream(destination, "wt"))
                        .bufferedWriter().use { it.write(report) }
                }
                store.note = store.message(R.string.diagnostics_saved)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                Diagnostics.event("diagnostics.failed")
                store.note = store.message(R.string.diagnostics_failed)
            }
        }
    }
    Group {
        Row(
            Modifier.fillMaxWidth().clickable { save.launch("Kotolia-diagnostics.txt") }.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Icon(Icons.Rounded.Description, null, tint = MaterialTheme.colorScheme.primary)
            Column {
                Text(stringResource(R.string.export_diagnostics))
                Text(stringResource(R.string.diagnostics_info), style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
