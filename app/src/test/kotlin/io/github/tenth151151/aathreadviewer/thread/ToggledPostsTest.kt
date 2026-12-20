package io.github.tenth151151.aathreadviewer.thread

import androidx.compose.runtime.saveable.SaverScope
import org.junit.Assert.assertEquals
import org.junit.Test

class ToggledPostsTest {
    @Test
    fun `切り替えていない番号を切り替えると集まりに足す`() {
        assertEquals(setOf(5, 2), toggleNumber(setOf(5), 2))
    }

    @Test
    fun `切り替えた番号を切り替えると集まりから外す`() {
        assertEquals(setOf(5), toggleNumber(setOf(5, 2), 2))
    }

    @Test
    fun `切り替えた番号の集まりを保存して戻すと、同じ集まりになる`() {
        val saved = with(toggledPostsSaver) { SaverScope { true }.save(setOf(5, 2)) }
        assertEquals(setOf(5, 2), toggledPostsSaver.restore(requireNotNull(saved)))
    }

    @Test
    fun `保存した形は、番号を小さい順に並べた整数のリストになる`() {
        val saved = with(toggledPostsSaver) { SaverScope { true }.save(setOf(5, 2, 11)) }
        assertEquals(listOf(2, 5, 11), saved)
    }
}
