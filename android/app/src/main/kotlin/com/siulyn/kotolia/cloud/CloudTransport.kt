package com.siulyn.kotolia.cloud

import com.siulyn.kotolia.core.RowData
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.URL
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLException
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.*
import org.json.JSONObject

internal class Credential(value: String) {
    val token = value.trim()
    init {
        if (token.isEmpty() || token.length > 4096 || token.any { it.code !in 33..126 })
            throw CloudFailure(CloudIssue.Credential)
    }

    override fun toString() = "Credential"
}

internal interface CloudTransport {
    suspend fun complete(endpoint: String, credential: Credential, body: RowData): RowData
    suspend fun models(endpoint: String, credential: Credential): RowData
}

internal fun httpFailure(code: Int, after: String?): CloudFailure {
    val issue = when (code) {
        401, 403 -> CloudIssue.Authentication
        404 -> CloudIssue.Model
        408, 504 -> CloudIssue.Timeout
        429 -> CloudIssue.Throttled
        in 300..399 -> CloudIssue.Redirect
        in 500..599 -> CloudIssue.Unavailable
        else -> CloudIssue.Unsupported
    }
    return CloudFailure(issue, after?.toLongOrNull()?.coerceIn(0, 60)?.times(1000L) ?: 0L)
}

internal class HttpsCloudTransport : CloudTransport {
    override suspend fun complete(endpoint: String, credential: Credential, body: RowData): RowData =
        exchange(endpoint(endpoint), credential, body)

    override suspend fun models(endpoint: String, credential: Credential): RowData =
        exchange(endpoint(endpoint).removeSuffix("/chat/completions") + "/models", credential, null)

    private suspend fun exchange(address: String, credential: Credential, body: RowData?): RowData =
        withContext(Dispatchers.IO) {
            suspendCancellableCoroutine { continuation ->
                val connection = URL(address).openConnection() as HttpsURLConnection
                continuation.invokeOnCancellation {
                    Dispatchers.IO.dispatch(EmptyCoroutineContext) { runCatching { connection.disconnect() } }
                }
                try {
                    if (!continuation.isActive) return@suspendCancellableCoroutine
                    connection.apply {
                        instanceFollowRedirects = false
                        useCaches = false
                        connectTimeout = 15_000
                        readTimeout = 60_000
                        requestMethod = if (body == null) "GET" else "POST"
                        setRequestProperty("Accept", "application/json")
                        setRequestProperty("Authorization", "Bearer ${credential.token}")
                    }
                    if (body != null) {
                        val bytes = body.toString().toByteArray()
                        connection.doOutput = true
                        connection.setFixedLengthStreamingMode(bytes.size)
                        connection.setRequestProperty("Content-Type", "application/json; charset=utf-8")
                        if (!continuation.isActive) return@suspendCancellableCoroutine
                        connection.outputStream.use {
                            if (continuation.isActive) it.write(bytes)
                        }
                    }
                    if (!continuation.isActive) return@suspendCancellableCoroutine
                    val status = connection.responseCode
                    if (status !in 200..299) throw httpFailure(status, connection.getHeaderField("Retry-After"))
                    val buffer = ByteArrayOutputStream()
                    connection.inputStream.use { input ->
                        val chunk = ByteArray(8192)
                        while (continuation.isActive) {
                            val count = input.read(chunk)
                            if (count < 0) break
                            if (buffer.size() + count > 512 * 1024) throw CloudFailure(CloudIssue.InvalidReply)
                            buffer.write(chunk, 0, count)
                        }
                    }
                    if (continuation.isActive) {
                        val raw = buffer.toString("UTF-8")
                        if (!withinJsonDepth(raw, 48)) throw CloudFailure(CloudIssue.InvalidReply)
                        continuation.resume(JSONObject(raw))
                    }
                } catch (error: Exception) {
                    val safe = when (error) {
                        is CloudFailure -> error
                        is SocketTimeoutException -> CloudFailure(CloudIssue.Timeout)
                        is SSLException -> CloudFailure(CloudIssue.Security)
                        is IOException -> CloudFailure(CloudIssue.Connection)
                        else -> CloudFailure(CloudIssue.InvalidReply)
                    }
                    if (continuation.isActive) continuation.resumeWithException(safe)
                } finally {
                    runCatching { connection.disconnect() }
                }
            }
        }
}
