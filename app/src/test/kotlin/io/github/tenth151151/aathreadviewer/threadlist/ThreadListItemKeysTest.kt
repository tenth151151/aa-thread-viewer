package io.github.tenth151151.aathreadviewer.threadlist

import io.github.tenth151151.aathreadviewer.dat.SubjectEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ThreadListItemKeysTest {
    private fun entry(key: String) = SubjectEntry(key, "title", 1)

    @Test
    fun `重複しないキーは、それぞれ別の key になる`() {
        val keys = threadItemKeys(listOf(entry("1700000001"), entry("1700000002")))

        assertEquals(listOf("thread:1700000001", "thread:1700000002"), keys)
    }

    @Test
    fun `同じキーが複数回出ても、key は重ならない`() {
        val keys = threadItemKeys(listOf(entry("1"), entry("2"), entry("1"), entry("1")))

        assertEquals(listOf("thread:1", "thread:2", "thread:1#1", "thread:1#2"), keys)
        assertEquals(keys.size, keys.toSet().size)
    }

    @Test
    fun `位置がずれても、同じ順番で出た同じキーの key は変わらない`() {
        val before = threadItemKeys(listOf(entry("1"), entry("2")))
        val after = threadItemKeys(listOf(entry("3"), entry("1"), entry("2")))

        assertEquals(before[0], after[1])
        assertEquals(before[1], after[2])
    }

    @Test
    fun `空の一覧では key も空になる`() {
        assertTrue(threadItemKeys(emptyList()).isEmpty())
    }

    @Test
    fun `キーに井桁が入っていて別のスレッドの key と重なるときも、key は重ならない`() {
        val keys = threadItemKeys(listOf(entry("1"), entry("1"), entry("1#1")))

        assertEquals(keys.size, keys.toSet().size)
    }

    @Test
    fun `過去ログの key は、キーごとに別で、現行のスレッドの key とも、メッセージの key とも重ならない`() {
        val threadKeys = threadItemKeys(listOf(entry("1"), entry("1"), entry("#1"), entry("pastlog:1")))
        val pastLogKeys = listOf("1", "01", "pastlog:1").map { pastLogItemKey(it) }

        assertEquals(listOf("pastlog:1", "pastlog:01", "pastlog:pastlog:1"), pastLogKeys)
        assertEquals(pastLogKeys.size, pastLogKeys.toSet().size)
        assertTrue((threadKeys + MESSAGE_ITEM_KEY).none { it in pastLogKeys })
    }
}
