package com.siulyn.kotolia.downloads

import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test

class DownloadBudgetTest {
    @Test fun videosShareRequestSlots() = runBlocking {
        var active = 0
        var peak = 0
        val budgets = List(6) { DownloadBudget() }
        coroutineScope {
            for (budget in budgets) repeat(16) {
                launch {
                    budget.run {
                        active++
                        peak = maxOf(peak, active)
                        try { yield() } finally { active-- }
                    }
                }
            }
        }
        assertEquals(24, peak)
        assertEquals(0, active)
    }

    @Test fun throttlingReducesConcurrencyAndRetries() = runBlocking {
        val budget = DownloadBudget()
        var attempts = 0
        budget.run {
            attempts++
            if (attempts == 1) throw DownloadThrottle()
        }
        assertEquals(2, attempts)
        assertTrue(budget.limited)
        var active = 0
        coroutineScope {
            repeat(6) {
                launch {
                    budget.run {
                        assertEquals(0, active++)
                        yield()
                        active--
                    }
                }
            }
        }
    }
}
