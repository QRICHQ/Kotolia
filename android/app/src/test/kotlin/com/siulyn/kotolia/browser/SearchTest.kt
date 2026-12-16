package com.siulyn.kotolia.browser

import org.junit.Assert.*
import org.junit.Test

class SearchTest {
    @Test fun distinguishesSearchAndAddress() {
        listOf("GitHub", "今日天气", "C++", "two words", "what is a.b?").forEach {
            assertTrue(it, isSearchQuery(it))
        }
        listOf("", "example.org", "https://example.com", "localhost:8080", "192.168.1.1", "例子.中国",
            "user:pass@site.com", "file:///etc", "javascript:alert(1)", "https://bad input").forEach {
            assertFalse(it, isSearchQuery(it))
        }
    }
}
