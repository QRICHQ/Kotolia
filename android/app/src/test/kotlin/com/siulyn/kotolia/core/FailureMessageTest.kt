package com.siulyn.kotolia.core

import com.siulyn.kotolia.R
import org.junit.Assert.assertEquals
import org.junit.Test

class FailureMessageTest {
    private val label: (Int) -> String = { "resource-$it" }

    @Test fun unknownErrorsNeverDisplayTechnicalDetails() {
        val raw = "index bookmark_parent already exists"
        assertEquals(label(R.string.core_database_failed), coreErrorMessage("database_failure", raw, label))
        assertEquals(label(R.string.core_operation_failed), coreErrorMessage("core_failure", raw, label))
        assertEquals(label(R.string.core_operation_failed), failureMessage(IllegalStateException(raw), label))
        assertEquals(label(R.string.core_network_failed), failureMessage(java.net.UnknownHostException(raw), label))
        assertEquals(label(R.string.core_file_access_failed), failureMessage(SecurityException(raw), label))
    }

    @Test fun preservesKnownMessagesAndUserLabels() {
        assertEquals("Custom", localizedCoreMessage("Custom", label))
        val failure = runCatching { checkForUser(false) { label(R.string.seek_unsupported) } }.exceptionOrNull()
        assertEquals(label(R.string.seek_unsupported), failureMessage(failure as UserFailure, label))
        assertEquals(label(R.string.core_invalid_video_range), coreErrorMessage("range", "Invalid video range", label))
        assertEquals(label(R.string.core_update_kotolia_to_open_this_library),
            coreErrorMessage("database_too_new", "", label))
    }
}
