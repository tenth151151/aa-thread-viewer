package io.github.tenth151151.aathreadviewer

import androidx.navigation3.runtime.NavKey
import io.github.tenth151151.aathreadviewer.boardlist.BoardListKey
import io.github.tenth151151.aathreadviewer.threadlist.ThreadListKey
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BackStackTest {
    private val boardA = ThreadListKey("https://example.com/a/", "A")
    private val boardB = ThreadListKey("https://example.com/b/", "B")

    @Test
    fun `板一覧が一番上のときは積む`() {
        val stack = mutableListOf<NavKey>(BoardListKey)

        assertTrue(stack.pushThreadList(boardA))
        assertEquals(listOf(BoardListKey, boardA), stack)
    }

    @Test
    fun `一番上が同じ板のスレッド一覧のときは積まない`() {
        val stack = mutableListOf<NavKey>(BoardListKey, boardA)

        assertFalse(stack.pushThreadList(boardA))
        assertEquals(listOf(BoardListKey, boardA), stack)
    }

    @Test
    fun `一番上が別の板のスレッド一覧のときも積まない`() {
        val stack = mutableListOf<NavKey>(BoardListKey, boardA)

        assertFalse(stack.pushThreadList(boardB))
        assertEquals(listOf(BoardListKey, boardA), stack)
    }

    @Test
    fun `一番上が板一覧なら、下にスレッド一覧があっても積む`() {
        val stack = mutableListOf<NavKey>(boardA, BoardListKey)

        assertTrue(stack.pushThreadList(boardA))
        assertEquals(listOf(boardA, BoardListKey, boardA), stack)
    }

    @Test
    fun `空のときは積む`() {
        val stack = mutableListOf<NavKey>()

        assertTrue(stack.pushThreadList(boardA))
        assertEquals(listOf<NavKey>(boardA), stack)
    }
}
