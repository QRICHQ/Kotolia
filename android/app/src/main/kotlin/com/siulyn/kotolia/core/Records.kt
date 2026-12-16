package com.siulyn.kotolia.core

import org.json.JSONObject

internal typealias RowData = JSONObject

internal fun RowData.s(key: String) = if (isNull(key)) "" else optString(key)

internal fun RowData.list(key: String): List<RowData> {
    val a = optJSONArray(key) ?: return emptyList()
    return List(a.length()) { a.getJSONObject(it) }
}

internal fun obj(vararg args: Pair<String, Any>) =
    JSONObject().also { data -> args.forEach { data.put(it.first, it.second) } }
