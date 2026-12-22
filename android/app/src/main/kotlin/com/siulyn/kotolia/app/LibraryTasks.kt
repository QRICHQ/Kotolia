package com.siulyn.kotolia.app

import com.siulyn.kotolia.R
import com.siulyn.kotolia.diagnostics.Diagnostics
import com.siulyn.kotolia.subtitles.pollCaptionTask
import kotlinx.coroutines.*

internal fun LibraryStore.runLibraryTask(
    kind: LibraryTask, label: String, translating: Boolean,
    inferring: () -> Boolean, work: suspend () -> Unit,
) {
    val run = tasks.begin(kind, id, studioRevision, label)
    if (run == null) {
        note = message(R.string.wait_for_the_current_task_to_finish)
        return
    }
    launch {
        run.worker = currentCoroutineContext().job
        Diagnostics.event("task.started")
        val status = launch { pollCaptionTask(translating, inferring) }
        var outcome = TaskOutcome.Succeeded
        try {
            tasks.started(run)
            work()
        } catch (error: Exception) {
            // The core can report a requested stop as a failed call.
            if (!stopping && error !is CancellationException) {
                outcome = TaskOutcome.Failed
                throw error
            }
            outcome = TaskOutcome.Cancelled
            throw CancellationException("Stopped", error)
        } finally {
            tasks.finishing(run, outcome)
            Diagnostics.event(when (tasks.lastOutcome) {
                TaskOutcome.Succeeded -> "task.completed"
                TaskOutcome.Cancelled -> "task.cancelled"
                else -> "task.failed"
            })
            try {
                withContext(NonCancellable) {
                    status.cancelAndJoin()
                    run.cancellation?.join()
                    finishCaptions()
                    reload()
                    if (run.matches(id, studioRevision)) refreshSubtitles(run.media, confirmed = true)
                }
            } finally {
                tasks.release(run)
            }
        }
    }
}

internal fun LibraryStore.stopLibraryTask() {
    val run = tasks.stop() ?: return
    cloud.cancel()
    // A late global cancel must never reach the next owner of the native worker.
    run.cancellation = launch {
        try {
            if (run.usesCore && run.worker?.isActive == true) request("cancel")
        } finally {
            run.worker?.cancel()
        }
    }
}
