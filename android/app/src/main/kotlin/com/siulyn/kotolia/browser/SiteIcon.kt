package com.siulyn.kotolia.browser

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.security.MessageDigest

private fun siteFile(context: Context, address: String): File? {
    val uri = Uri.parse(address)
    val host = uri.host?.lowercase() ?: return null
    if (uri.scheme !in listOf("http", "https")) return null
    val origin = "${uri.scheme}://$host:${uri.port}"
    val key = MessageDigest.getInstance("SHA-256").digest(origin.toByteArray()).joinToString("") { "%02x".format(it) }
    return File(File(context.cacheDir, "site-icons"), key)
}

internal suspend fun cacheSiteIcon(context: Context, address: String, icon: Bitmap) = withContext(Dispatchers.IO) {
    runCatching {
        val file = siteFile(context, address) ?: return@runCatching
        val folder = file.parentFile ?: return@runCatching
        folder.mkdirs()
        val image = Bitmap.createScaledBitmap(icon, 64, 64, true)
        file.outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
        val entries = folder.listFiles().orEmpty()
        if (entries.size > 256) entries.sortedBy { it.lastModified() }.take(entries.size - 256).forEach { it.delete() }
    }
    Unit
}

@Composable
internal fun SiteIcon(address: String, fallback: @Composable () -> Unit) {
    val context = LocalContext.current
    val icon by produceState<Bitmap?>(null, address) {
        value = null
        value = withContext(Dispatchers.IO) {
            runCatching { siteFile(context, address)?.takeIf { it.isFile }?.let { BitmapFactory.decodeFile(it.path) } }.getOrNull()
        }
    }
    val image = icon
    if (image == null) fallback()
    else Image(image.asImageBitmap(), null, Modifier.size(24.dp))
}
