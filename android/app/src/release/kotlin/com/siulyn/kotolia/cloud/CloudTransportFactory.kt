package com.siulyn.kotolia.cloud

@Suppress("UNUSED_PARAMETER")
internal fun cloudTransport(packageName: String): CloudTransport = HttpsCloudTransport()
