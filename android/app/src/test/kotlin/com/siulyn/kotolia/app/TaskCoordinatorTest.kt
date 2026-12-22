package com.siulyn.kotolia.app

import org.junit.Assert.*
import org.junit.Test

class TaskCoordinatorTest {
    @Test fun allOperationsKeepExclusiveOwnershipUntilCleanup() {
        for (kind in LibraryTask.entries) {
            val tasks = TaskCoordinator()
            val run = requireNotNull(tasks.begin(kind, "A", 2, ""))
            assertTrue(tasks.busy)
            assertEquals(TaskPhase.Preparing, tasks.phase)
            assertEquals(kind != LibraryTask.Cloud, run.usesCore)
            tasks.started(run)
            tasks.label = "Changed"
            assertEquals(TaskPhase.Running, tasks.phase)
            for (other in LibraryTask.entries) assertNull(tasks.begin(other, "B", 3, ""))
            assertSame(run, tasks.stop())
            assertNull(tasks.stop())
            tasks.started(run)
            assertEquals(TaskPhase.Cancelling, tasks.phase)
            tasks.finishing(run, TaskOutcome.Failed)
            assertNull(tasks.stop())
            assertNull(tasks.begin(kind, "A", 2, ""))
            tasks.release(run)
            assertEquals(TaskOutcome.Cancelled, tasks.lastOutcome)
            assertFalse(tasks.busy)
        }
    }

    @Test fun lateCleanupCannotReleaseAnotherOwnerEvenOnTheSameMedia() {
        val tasks = TaskCoordinator()
        val old = requireNotNull(tasks.begin(LibraryTask.Watch, "A", 1, ""))
        assertSame(old, tasks.stop())
        tasks.finishing(old, TaskOutcome.Cancelled)
        tasks.release(old)
        val current = requireNotNull(tasks.begin(LibraryTask.Watch, "A", 3, ""))
        assertFalse(old.matches("A", 3))
        assertFalse(old.matches("B", 1))
        assertTrue(current.matches("A", 3))
        tasks.finishing(old, TaskOutcome.Succeeded)
        tasks.release(old)
        assertSame(current, tasks.owner)
        tasks.finishing(current, TaskOutcome.Failed)
        tasks.release(current)
        assertEquals(TaskOutcome.Failed, tasks.lastOutcome)
        assertEquals(TaskPhase.Idle, tasks.phase)
    }
}
