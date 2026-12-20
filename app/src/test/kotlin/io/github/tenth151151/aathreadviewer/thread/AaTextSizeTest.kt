package io.github.tenth151151.aathreadviewer.thread

import org.junit.Assert.assertEquals
import org.junit.Test

class AaTextSizeTest {
    @Test
    fun `幅に収まるときは上限の大きさにする`() {
        assertEquals(48, aaTextSizePx(1000f, 500f, 48f, 8f))
    }

    @Test
    fun `幅がちょうど収まるときは上限の大きさにする`() {
        assertEquals(48, aaTextSizePx(1000f, 1000f, 48f, 8f))
        assertEquals(48, aaTextSizePx(3.3f, 3.3f, 48f, 8f))
    }

    @Test
    fun `幅に収まらないときは上限に幅の比を掛けた大きさにする`() {
        assertEquals(24, aaTextSizePx(500f, 1000f, 48f, 8f))
    }

    @Test
    fun `縮めた大きさは整数の px に切り下げる`() {
        // 48 × 333 / 1000 は 15.984 になる。
        assertEquals(15, aaTextSizePx(333f, 1000f, 48f, 8f))
    }

    @Test
    fun `上限が整数でないときも整数の px に切り下げる`() {
        assertEquals(47, aaTextSizePx(1000f, 500f, 47.6f, 8f))
    }

    @Test
    fun `縮めた大きさが下限を整数に切り上げた値を下回るときは、その値にする`() {
        // 48 × 100 / 1000 は 4.8 で、下限 8.2 を切り上げた 9 を下回る。
        assertEquals(9, aaTextSizePx(100f, 1000f, 48f, 8.2f))
    }

    @Test
    fun `縮めた大きさがちょうど下限を切り上げた値のときはそのままにする`() {
        assertEquals(9, aaTextSizePx(250f, 1000f, 36f, 8.2f))
    }

    @Test
    fun `下限が整数のときは切り上げても変わらない`() {
        assertEquals(8, aaTextSizePx(100f, 1000f, 48f, 8f))
    }

    @Test
    fun `測った幅が 0 のときは縮めない`() {
        assertEquals(48, aaTextSizePx(1000f, 0f, 48f, 8f))
    }

    @Test
    fun `測った幅が負のときも縮めない`() {
        assertEquals(48, aaTextSizePx(1000f, -1f, 48f, 8f))
    }

    @Test
    fun `使える幅が 0 のときは下限を切り上げた値にする`() {
        assertEquals(9, aaTextSizePx(0f, 1000f, 48f, 8.2f))
    }

    @Test
    fun `使える幅が負のときも下限を切り上げた値にする`() {
        assertEquals(9, aaTextSizePx(-5f, 1000f, 48f, 8.2f))
    }

    @Test
    fun `測った幅と使える幅がどちらも 0 以下のときは縮めない`() {
        assertEquals(48, aaTextSizePx(0f, 0f, 48f, 8f))
    }

    @Test
    fun `下限が上限より大きいときは下限を切り上げた値にする`() {
        assertEquals(12, aaTextSizePx(1000f, 500f, 10f, 12f))
    }

    @Test
    fun `下限を切り上げると上限を超えるときも下限を切り上げた値にする`() {
        // 上限の切り下げは 12、下限の切り上げは 13。8sp を下回らないことを、上限を守ることより優先する。
        assertEquals(13, aaTextSizePx(1000f, 500f, 12.5f, 12.2f))
    }
}
