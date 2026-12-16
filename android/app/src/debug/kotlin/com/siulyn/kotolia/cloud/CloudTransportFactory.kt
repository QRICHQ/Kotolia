package com.siulyn.kotolia.cloud

import com.siulyn.kotolia.core.RowData
import com.siulyn.kotolia.core.obj
import kotlinx.coroutines.delay
import org.json.JSONArray

// The isolated viewing build never falls through to an external provider.
internal fun cloudTransport(packageName: String): CloudTransport =
    if (packageName == "com.siulyn.kotolia.viewing") ViewingTransport else HttpsCloudTransport()

private object ViewingTransport : CloudTransport {
    private suspend fun authenticate(credential: Credential) {
        delay(400)
        if (credential.token != "viewing-fixture") throw CloudFailure(CloudIssue.Authentication)
    }

    override suspend fun complete(endpoint: String, credential: Credential, body: RowData): RowData {
        authenticate(credential)
        if (body.optJSONArray("messages")?.length() != 2) throw CloudFailure(CloudIssue.Unsupported)
        val answer = obj("content" to "Mock translation")
        return obj("choices" to JSONArray().put(obj("message" to answer, "finish_reason" to "stop")))
    }

    override suspend fun models(endpoint: String, credential: Credential): RowData {
        authenticate(credential)
        return obj("data" to JSONArray().put(obj("id" to "viewing-model")))
    }
}
