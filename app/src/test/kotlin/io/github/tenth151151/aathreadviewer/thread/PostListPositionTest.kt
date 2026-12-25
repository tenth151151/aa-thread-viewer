package io.github.tenth151151.aathreadviewer.thread

import androidx.compose.ui.unit.dp
import io.github.tenth151151.aathreadviewer.dat.Post
import io.github.tenth151151.aathreadviewer.data.ReadingPosition
import org.junit.Assert.assertEquals
import org.junit.Test

class PostListPositionTest {
    private val posts = (1..5).map { Post.Unreadable(it) }

    // 添字 0 は見出しで、添字 n は posts の n 番目のレスである。
    private fun item(
        index: Int,
        offset: Int,
        size: Int = 100,
    ) = ListItemBounds(index = index, offset = offset, size = size)

    private fun shown(
        vararg items: ListItemBounds,
        bottomLimit: Int = 1000,
    ) = shownPosition(items.toList(), posts, bottomLimit)

    @Test
    fun `いちばん上に見えているレスと、下端まで出たいちばん下のレスを返す`() {
        assertEquals(
            ReadingPosition(lastViewed = 2, readUpTo = 3),
            shown(item(2, -50), item(3, 50), item(4, 150), bottomLimit = 200),
        )
    }

    @Test
    fun `下端が見える範囲の端にそろったレスは、下端まで出たことにする`() {
        assertEquals(ReadingPosition(lastViewed = 4, readUpTo = 5), shown(item(4, 0), item(5, 100), bottomLimit = 200))
    }

    @Test
    fun `見出しが見えているときは、最後に見ていた位置を 1 にする`() {
        assertEquals(ReadingPosition(lastViewed = 1, readUpTo = 1), shown(item(0, -10), item(1, 90), item(2, 190), bottomLimit = 200))
    }

    @Test
    fun `下端が画面の上の端より上にある項目は、見えていないものにする`() {
        assertEquals(ReadingPosition(lastViewed = 3, readUpTo = 3), shown(item(2, -100), item(3, 0), bottomLimit = 100))
    }

    @Test
    fun `下端まで出たレスがない長いレスの途中では、その 1 つ前までを読んだことにする`() {
        assertEquals(ReadingPosition(lastViewed = 3, readUpTo = 2), shown(item(3, -500, size = 2000), bottomLimit = 1000))
    }

    @Test
    fun `1 番のレスの下端も出ていないときは、読んだところは 0`() {
        assertEquals(ReadingPosition(lastViewed = 1, readUpTo = 0), shown(item(0, 0), item(1, 100, size = 2000), bottomLimit = 1000))
    }

    @Test
    fun `配置が決まっていないときは返さない`() {
        assertEquals(null, shown())
        assertEquals(null, shown(item(1, 0), bottomLimit = 0))
        assertEquals(null, shown(item(0, -100), bottomLimit = 1000))
    }

    // --- 開いたときの位置 ---

    @Test
    fun `最初に出すレスが 1 のときは、見出しから出す`() {
        assertEquals(ListStart(index = 0, offset = 0), listStart(posts, initialPosition = 1, unreadFrom = null, gap = 16))
    }

    @Test
    fun `最初に出すレスの項目の、線の分の余白を飛ばして、レスの先頭を上にそろえる`() {
        assertEquals(ListStart(index = 3, offset = 16), listStart(posts, initialPosition = 3, unreadFrom = 5, gap = 16))
    }

    @Test
    fun `最初に出すレスのすぐ前に線があるときは、線から出す`() {
        assertEquals(ListStart(index = 3, offset = 0), listStart(posts, initialPosition = 3, unreadFrom = 3, gap = 16))
    }

    // --- 区切り線の分の余白 ---

    @Test
    fun `区切り線を出さないスレッドの余白は、ラベルの高さによらず 16dp`() {
        assertEquals(16.dp, separatorSpace(hasSeparator = false, labelHeight = 32.dp))
    }

    @Test
    fun `区切り線を出すスレッドの余白は、ラベルの高さが 16dp より大きければ、その高さ`() {
        assertEquals(32.dp, separatorSpace(hasSeparator = true, labelHeight = 32.dp))
        assertEquals(16.dp, separatorSpace(hasSeparator = true, labelHeight = 12.dp))
    }
}
