package io.github.tenth151151.aathreadviewer

import androidx.navigation3.runtime.NavKey
import io.github.tenth151151.aathreadviewer.boardlist.BoardListKey
import io.github.tenth151151.aathreadviewer.fontlicense.FontLicenseKey
import io.github.tenth151151.aathreadviewer.thread.BoardThreadKey
import io.github.tenth151151.aathreadviewer.thread.LocalDatKey
import io.github.tenth151151.aathreadviewer.threadlist.ThreadListKey
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BackStackTest {
    private val boardA = ThreadListKey("https://example.com/a/", "A")
    private val boardB = ThreadListKey("https://example.com/b/", "B")
    private val boardThread = BoardThreadKey("https://example.com/a/", "1700000001")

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

    @Test
    fun `スレッド一覧が一番上のときはスレッドの画面を積む`() {
        val stack = mutableListOf<NavKey>(BoardListKey, boardA)

        assertTrue(stack.pushThread(boardThread))
        assertEquals(listOf(BoardListKey, boardA, boardThread), stack)
    }

    @Test
    fun `一番上が板のスレッドの画面のときはスレッドの画面を積まない`() {
        val stack = mutableListOf<NavKey>(BoardListKey, boardA, boardThread)

        assertFalse(stack.pushThread(BoardThreadKey("https://example.com/board/", "1700000002")))
        assertEquals(listOf(BoardListKey, boardA, boardThread), stack)
    }

    @Test
    fun `一番上が端末のdatのスレッドの画面のときもスレッドの画面を積まない`() {
        val localDat = LocalDatKey("content://example/document/1")
        val stack = mutableListOf<NavKey>(BoardListKey, localDat)

        assertFalse(stack.pushThread(boardThread))
        assertEquals(listOf(BoardListKey, localDat), stack)
    }

    @Test
    fun `板一覧が一番上のときはフォントのライセンスを積む`() {
        val stack = mutableListOf<NavKey>(BoardListKey)

        assertTrue(stack.pushFontLicense())
        assertEquals(listOf(BoardListKey, FontLicenseKey), stack)
    }

    @Test
    fun `一番上がフォントのライセンスのときは積まない`() {
        val stack = mutableListOf<NavKey>(BoardListKey, FontLicenseKey)

        assertFalse(stack.pushFontLicense())
        assertEquals(listOf(BoardListKey, FontLicenseKey), stack)
    }

    @Test
    fun `一番上が板一覧なら、下にフォントのライセンスがあっても積む`() {
        val stack = mutableListOf<NavKey>(FontLicenseKey, BoardListKey)

        assertTrue(stack.pushFontLicense())
        assertEquals(listOf(FontLicenseKey, BoardListKey, FontLicenseKey), stack)
    }

    @Test
    fun `一番上がフォントのライセンスのときはスレッド一覧を積まない`() {
        val stack = mutableListOf<NavKey>(BoardListKey, FontLicenseKey)

        assertFalse(stack.pushThreadList(boardA))
        assertEquals(listOf(BoardListKey, FontLicenseKey), stack)
    }

    @Test
    fun `一番上がスレッド一覧のときはフォントのライセンスを積まない`() {
        val stack = mutableListOf<NavKey>(BoardListKey, boardA)

        assertFalse(stack.pushFontLicense())
        assertEquals(listOf(BoardListKey, boardA), stack)
    }
}
