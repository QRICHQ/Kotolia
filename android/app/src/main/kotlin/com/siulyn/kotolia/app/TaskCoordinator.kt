package com.siulyn.kotolia.app

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Job

/** One foreground operation owns the shared worker through cancellation and the last refresh. */
internal enum class LibraryTask { Import, Copy, Models, Inference, Watch, Cloud }
internal enum class TaskPhase { Idle, Preparing, Running, Cancelling, Finishing }
internal enum class TaskOutcome { Succeeded, Cancelled, Failed }

internal class TaskRun(val kind: LibraryTask, val media: String, val revision: Long) {
    var worker: Job? = null
    var cancellation: Job? = null
    val usesCore get() = kind != LibraryTask.Cloud
    fun matches(id: String, version: Long) = media == id && revision == version
}

/** Main-thread only. A run's identity, never a translated label, controls admission. */
internal class TaskCoordinator {
    var owner by mutableStateOf<TaskRun?>(null)
        private set
    var phase by mutableStateOf(TaskPhase.Idle)
        private set
    var lastOutcome: TaskOutcome? = null
        private set
    var label by mutableStateOf("")
    var progress by mutableFloatStateOf(0f)
    val busy get() = owner != null
    val stopping get() = phase == TaskPhase.Cancelling || owner?.cancellation != null

    fun begin(kind: LibraryTask, media: String, revision: Long, text: String): TaskRun? {
        if (busy) return null
        label = text
        progress = 0f
        phase = TaskPhase.Preparing
        return TaskRun(kind, media, revision).also { owner = it }
    }

    fun started(run: TaskRun) {
        if (owner === run && phase == TaskPhase.Preparing) phase = TaskPhase.Running
    }

    fun stop(): TaskRun? {
        if (phase != TaskPhase.Preparing && phase != TaskPhase.Running) return null
        phase = TaskPhase.Cancelling
        return owner
    }

    fun finishing(run: TaskRun, result: TaskOutcome) {
        if (owner !== run || phase == TaskPhase.Finishing) return
        lastOutcome = if (phase == TaskPhase.Cancelling) TaskOutcome.Cancelled else result
        phase = TaskPhase.Finishing
    }

    fun release(run: TaskRun) {
        if (owner !== run || phase != TaskPhase.Finishing) return
        run.worker = null
        run.cancellation = null
        label = ""
        owner = null
        phase = TaskPhase.Idle
    }
}
