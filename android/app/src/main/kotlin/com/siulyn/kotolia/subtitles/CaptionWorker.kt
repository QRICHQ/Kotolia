package com.siulyn.kotolia.subtitles

import com.siulyn.kotolia.app.LibraryStore
import com.siulyn.kotolia.core.CaptionRequest
import com.siulyn.kotolia.core.RowData
import com.siulyn.kotolia.core.WindowResult
import com.siulyn.kotolia.core.s
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.*
import org.json.JSONArray

/** Reader and producer live in one scope. A cache hit can finish before a stream ever opens. */
internal class CaptionWorker(
    private val store: LibraryStore,
    private val source: CaptionSource,
    private val config: CaptionRequest,
) {
    private var windowEnds = JSONArray(source.plan.ends)
    private val prefetch = config.pipeline && config.local && config.localTranslation

    suspend fun process(
        input: RowData?, attempt: WindowAttempt? = null, nextEnd: Long = 0L, deferPast: Boolean = false,
    ): WindowResult = coroutineScope {
        val token = attempt?.token ?: source.session
        val priority = if (config.localTranslation) store.prepareTranslation(config.mediaId, token).second
            else store.captionPosition
        val args = config.arguments(token, priority,
            input?.optLong("anchor") ?: if (source.live) source.position else 0L,
            input?.optLong("end") ?: 0L, nextEnd, deferPast, source.previewing, windowEnds)
        val reader = async {
            val result = WindowResult(store.request(config.operation, *args))
            // The core persisted the plan. Retries before this point still need all boundaries.
            windowEnds = JSONArray()
            result
        }
        try {
            if (config.local) return@coroutineScope reader.await()
            val open = awaitCaptionStream(token,
                finished = { reader.isCompleted }, interrupted = { attempt?.interrupted == true },
                status = { store.request("status").s("stream") })
            if (open) source.feed(input, token, attempt?.connection ?: AtomicReference(null))
            reader.await()
        } finally {
            if (!reader.isCompleted) withContext(NonCancellable) {
                store.request("interruptWindow", "session" to token)
            }
        }
    }

    suspend fun generate(recognized: Set<Long>, publish: suspend () -> Unit) {
        val plan = source.plan
        val heard = recognized.toMutableSet()
        store.captions.coverage = plan.coverage(heard)
        var interrupted = false
        CaptionScheduler(plan.windows).use { queue ->
            while (true) {
                currentCoroutineContext().ensureActive()
                source.yieldToPlayer()
                val choice = queue.next(store.captionPosition, interrupted) ?: break
                interrupted = false
                val next = if (prefetch) choice.nextEnd else 0L
                val ready: (() -> Unit)? = if (next == 0L) null else {
                    { store.captions.coverage = plan.coverage(heard + choice.window.start) }
                }
                var attempt = WindowAttempt(choice.window, ready)
                store.captionTask.attempt = attempt
                try {
                    val result = if (config.local) {
                        process(choice.window.row, attempt, next, choice.deferPast)
                    } else retryCaption(changed = { source.changed }, interrupted = { attempt.interrupted }) { retry ->
                        if (retry > 0) {
                            attempt = WindowAttempt(choice.window)
                            store.captionTask.attempt = attempt
                        }
                        source.reconnect()
                        if (attempt.interrupted) throw CancellationException("Window interrupted")
                        process(choice.window.row, attempt, deferPast = choice.deferPast)
                    }
                    val remaining = queue.commit(choice, result)
                    heard.add(choice.window.start)
                    heard.addAll(result.completed)
                    store.captions.coverage = plan.coverage(heard)
                    publish()
                    if (remaining == 0) break
                } catch (error: Exception) {
                    currentCoroutineContext().ensureActive()
                    if (!attempt.interrupted) throw error
                    // Even an interrupted decoder may already have committed individual rows.
                    store.refreshSubtitles(config.mediaId)
                } finally {
                    interrupted = attempt.interrupted
                    store.captionTask.attempt = null
                }
            }
        }
    }
}

/** A cache hit may complete while status is in flight, even if the response still names this session. */
internal suspend fun awaitCaptionStream(
    token: String, finished: () -> Boolean, interrupted: () -> Boolean,
    status: suspend () -> String, sleep: suspend () -> Unit = { delay(60) },
): Boolean {
    while (!finished()) {
        currentCoroutineContext().ensureActive()
        if (interrupted()) throw CancellationException("Window interrupted")
        val current = status()
        currentCoroutineContext().ensureActive()
        if (finished()) return false
        if (interrupted()) throw CancellationException("Window interrupted")
        if (current == token) return true
        sleep()
    }
    return false
}
