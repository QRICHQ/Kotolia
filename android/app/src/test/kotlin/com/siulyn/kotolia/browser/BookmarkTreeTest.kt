package com.siulyn.kotolia.browser

import com.siulyn.kotolia.core.obj
import org.junit.Assert.*
import org.junit.Test

class BookmarkTreeTest {
    @Test fun movingFolderExcludesTheWholeBranchButKeepsOtherBranches() {
        fun folder(id: String, parent: String = "") = obj("id" to id, "parent" to parent)
        val a = folder("a")
        val b = folder("b", "a")
        val c = folder("c", "b")
        val d = folder("d")
        val tree = BookmarkTree(listOf(a, b, c, d))
        assertEquals(listOf(a, d), tree.childrenOf(null))
        assertEquals(listOf(a, d), tree.destinations("b"))
        assertEquals(listOf(d), tree.destinations("a"))
        assertEquals(listOf(a, b, c, d), tree.destinations(null))
    }
}
