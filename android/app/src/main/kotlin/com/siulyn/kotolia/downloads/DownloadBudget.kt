package com.siulyn.kotolia.downloads

import java.net.HttpURLConnection
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

internal class DownloadThrottle(val seconds: Long = 0) : Exception()

internal fun HttpURLConnection.checkThrottle() {
    if (responseCode == 429 || responseCode == 503)
        throw DownloadThrottle(getHeaderField("Retry-After")?.toLongOrNull() ?: 0)
}

internal class DownloadBudget {
    companion object {
        private val requests = Semaphore(24)
    }

    private val recovery = Semaphore(1)
    private val retryAt = AtomicLong(Long.MIN_VALUE)
    private val now get() = System.nanoTime() / 1_000_000L
    val limited get() = now < retryAt.get() + 30_000L

    suspend fun <T> run(body: suspend () -> T): T {
        var attempt = 0
        while (true) {
            try {
                // Throttling can start while this request waits for a global permit.
                if (!limited) requests.withPermit {
                    if (!limited) return body()
                }
                return recovery.withPermit {
                    delay(retryAt.get() - now)
                    requests.withPermit { body() }
                }
            } catch (throttle: DownloadThrottle) {
                val until = now + maxOf(1L shl attempt, throttle.seconds.coerceAtMost(60)) * 1000L
                retryAt.updateAndGet { maxOf(it, until) }
                if (attempt == 2 || throttle.seconds > 60) throw throttle
                attempt++
            }
        }
    }
}
