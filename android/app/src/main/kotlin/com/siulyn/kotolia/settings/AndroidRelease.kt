package com.siulyn.kotolia.settings

import java.net.HttpURLConnection
import java.net.URL
import org.json.JSONArray

private const val repository = "QRICHQ/Kotolia"
private const val number = "(?:0|[1-9][0-9]*)"
private const val identifier = "(?:$number|[0-9]*[A-Za-z-][A-Za-z0-9-]*)"
private val pattern = Regex("""$number\.$number\.$number(?:-$identifier(?:\.$identifier)*)?""")

internal data class AndroidRelease(val version: String) : Comparable<AndroidRelease> {
    init { require(pattern.matches(version)) }

    val page get() = "https://github.com/$repository/releases/tag/v$version"
    private val core = version.substringBefore('-').split('.')
    private val suffix = version.substringAfter('-', "").takeIf { it.isNotEmpty() }?.split('.')

    override fun compareTo(other: AndroidRelease): Int {
        for (index in core.indices) {
            val order = comparePart(core[index], other.core[index])
            if (order != 0) return order
        }
        if (suffix == null) return if (other.suffix == null) 0 else 1
        if (other.suffix == null) return -1
        for ((left, right) in suffix.zip(other.suffix)) {
            val order = comparePart(left, right)
            if (order != 0) return order
        }
        return suffix.size.compareTo(other.suffix.size)
    }

    private fun comparePart(left: String, right: String): Int {
        val a = left.all(Char::isDigit)
        val b = right.all(Char::isDigit)
        if (a != b) return if (a) -1 else 1
        if (a && left.length != right.length) return left.length.compareTo(right.length)
        return left.compareTo(right)
    }

    companion object {
        fun select(items: JSONArray, includePrereleases: Boolean, current: AndroidRelease): AndroidRelease {
            var best = current
            for (index in 0 until items.length()) {
                val item = items.getJSONObject(index)
                val tag = item.getString("tag_name")
                if (item.getBoolean("draft") || !tag.startsWith("v") || !pattern.matches(tag.drop(1))) continue
                if (!includePrereleases && ('-' in tag || item.getBoolean("prerelease"))) continue
                val candidate = AndroidRelease(tag.drop(1))
                if (candidate <= best) continue
                val assets = item.getJSONArray("assets")
                if ((0 until assets.length()).any {
                    val asset = assets.getJSONObject(it)
                    asset.optString("state") == "uploaded" && asset.optString("name") == "Kotolia-$tag-arm64-v8a.apk"
                }) best = candidate
            }
            return best
        }

        fun check(installed: String, includePrereleases: Boolean): AndroidRelease? {
            val current = AndroidRelease(installed)
            var best = current
            var page = 1
            do {
                val url = URL("https://api.github.com/repos/$repository/releases?per_page=100&page=$page")
                val connection = url.openConnection() as HttpURLConnection
                val items = try {
                    connection.connectTimeout = 8000
                    connection.readTimeout = 10000
                    connection.instanceFollowRedirects = false
                    connection.useCaches = false
                    connection.setRequestProperty("User-Agent", "Kotolia-Android")
                    check(connection.responseCode == HttpURLConnection.HTTP_OK)
                    JSONArray(connection.inputStream.bufferedReader().use { it.readText() })
                } finally {
                    connection.disconnect()
                }
                best = select(items, includePrereleases, best)
                page++
            } while (items.length() == 100)
            return best.takeIf { it > current }
        }
    }
}
