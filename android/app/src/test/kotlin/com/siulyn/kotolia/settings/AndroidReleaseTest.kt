package com.siulyn.kotolia.settings

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class AndroidReleaseTest {
    private fun item(version: String) = JSONObject().apply {
        put("tag_name", "v$version")
        put("draft", false)
        put("prerelease", '-' in version)
        put("assets", JSONArray().put(JSONObject().put("name", "Kotolia-v$version-arm64-v8a.apk").put("state", "uploaded")))
    }

    @Test fun comparesPrereleasesAndPromotesStable() {
        val ordered = listOf("0.9.99", "0.10.0-alpha.1", "0.10.0-beta.2", "0.10.0-rc", "0.10.0-rc.2",
            "0.10.0-rc.10", "0.10.0", "1.0.0-alpha")
        for ((a, b) in ordered.zipWithNext()) assertTrue(AndroidRelease(a) < AndroidRelease(b))
        for (bad in listOf("1.0.0/other", "1.0.0-rc.01", "1.0.0-", "01.0.0", "1.0.0-a..b"))
            assertThrows(IllegalArgumentException::class.java) { AndroidRelease(bad) }
    }

    @Test fun choosesHighestEligibleRelease() {
        val items = JSONArray().put(item("0.3.0-rc.10")).put(item("0.3.0-rc.2")).put(item("0.2.0"))
            .put(item("1.0.0").put("draft", true)).put(item("3.0.0").put("assets", JSONArray()))
            .put(item("9.0.0/other")).put(item("0.3.0-beta").put("prerelease", false))
        fun best(pre: Boolean, version: String) = AndroidRelease.select(items, pre, AndroidRelease(version))
        assertEquals("0.2.0", best(false, "0.2.0-rc.1").version)
        assertEquals("https://github.com/QRICHQ/Kotolia/releases/tag/v0.3.0-rc.10", best(true, "0.2.0").page)
        assertEquals("0.3.0-rc.2", best(false, "0.3.0-rc.2").version)
        assertEquals("1.0.0", best(true, "1.0.0").version)
    }
}
