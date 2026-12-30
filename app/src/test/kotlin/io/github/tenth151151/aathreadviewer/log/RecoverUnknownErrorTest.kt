package io.github.tenth151151.aathreadviewer.log

import kotlinx.coroutines.CancellationException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Test

class RecoverUnknownErrorTest {
    private val log = FakeUnknownErrorLog()

    @Test
    fun `例外が出なければ、処理の値を返し、何も残さない`() {
        val value = log.recoverUnknownError("処理", onUnknownError = { "代わり" }) { "値" }

        assertEquals("値", value)
        assertEquals(emptyList<Pair<String, Throwable>>(), log.logged)
    }

    @Test
    fun `例外が出たら、処理を示す文と例外を残して、代わりの値を返す`() {
        val error = IllegalStateException("想定外")

        val value = log.recoverUnknownError("処理", onUnknownError = { "代わり" }) { throw error }

        assertEquals("代わり", value)
        assertEquals(listOf<Pair<String, Throwable>>("処理" to error), log.logged)
    }

    @Test
    fun `取り消しは、残さず、代わりの処理もせず、そのまま投げる`() {
        val cancellation = CancellationException("取り消し")
        var handled = false

        val thrown =
            assertThrows(CancellationException::class.java) {
                log.recoverUnknownError("処理", onUnknownError = { handled = true }) { throw cancellation }
            }

        assertSame(cancellation, thrown)
        assertEquals(false, handled)
        assertEquals(emptyList<Pair<String, Throwable>>(), log.logged)
    }

    @Test
    fun `Error は受けない`() {
        val error = AssertionError("誤り")

        val thrown = assertThrows(AssertionError::class.java) { log.recoverUnknownError("処理", onUnknownError = {}) { throw error } }

        assertSame(error, thrown)
        assertEquals(emptyList<Pair<String, Throwable>>(), log.logged)
    }
}
