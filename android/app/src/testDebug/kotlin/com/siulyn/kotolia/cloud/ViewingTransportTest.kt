package com.siulyn.kotolia.cloud

import com.siulyn.kotolia.core.obj
import kotlinx.coroutines.*
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class ViewingTransportTest {
    @Test fun debugTransportIsRestrictedToTheIsolatedViewingId() = runBlocking {
        assertTrue(cloudTransport("com.siulyn.kotolia") is HttpsCloudTransport)
        val mock = cloudTransport("com.siulyn.kotolia.viewing")
        assertFalse(mock is HttpsCloudTransport)
        val body = obj("messages" to JSONArray().put(JSONObject()).put(JSONObject()))
        val reply = mock.complete("https://example.test", Credential("viewing-fixture"), body)
        assertEquals("Mock translation", reply.getJSONArray("choices").getJSONObject(0)
            .getJSONObject("message").getString("content"))
    }

    @Test fun viewingBuildRejectsEveryOtherCredentialLocally() {
        val mock = cloudTransport("com.siulyn.kotolia.viewing")
        val failure = assertThrows(CloudFailure::class.java) {
            runBlocking { mock.models("https://example.test", Credential("wrong-fixture")) }
        }
        assertEquals(CloudIssue.Authentication, failure.issue)
    }
}
