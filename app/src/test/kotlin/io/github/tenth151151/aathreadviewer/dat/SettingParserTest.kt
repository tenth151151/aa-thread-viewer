package io.github.tenth151151.aathreadviewer.dat

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.Reader
import java.io.StringReader

class SettingParserTest {
    private fun parseText(text: String): SettingTxt? = SettingParser.parse(StringReader(text))

    @Test
    fun `BBS_TITLEの値を取り出す`() {
        val setting = parseText("BBS_TITLE=テスト板\nBBS_NONAME_NAME=名無し\ntimecount=20\n")

        assertEquals(SettingTxt(boardTitle = "テスト板"), setting)
    }

    @Test
    fun `BBS_TITLEの値は、最初のイコールのあとの全部で、中のイコールも含む`() {
        assertEquals(SettingTxt("a=b=c "), parseText("BBS_TITLE=a=b=c \n"))
    }

    @Test
    fun `BBS_TITLEが複数あるときは、最初の行を使う`() {
        assertEquals(SettingTxt("first"), parseText("BBS_TITLE=first\nBBS_TITLE=second\n"))
    }

    @Test
    fun `BBS_TITLEは、キーが完全に一致する行だけを使う`() {
        val text = "bbs_title=lower\nBBS_TITLE_PICTURE=pic\nXBBS_TITLE=x\nBBS_TITLE=right\n"

        assertEquals(SettingTxt("right"), parseText(text))
    }

    @Test
    fun `BBS_TITLEがないか、値が空か空白だけのときは、取れなかったとする`() {
        assertEquals(SettingTxt(null), parseText("BBS_NONAME_NAME=名無し\n"))
        assertEquals(SettingTxt(null), parseText("BBS_TITLE=\n"))
        assertEquals(SettingTxt(null), parseText("BBS_TITLE= 　\t\nBBS_NONAME_NAME=x\n"))
    }

    @Test
    fun `KEYイコールVALUEの形ではない行が1つでもあるときは、解析できなかったとする`() {
        val inputs =
            listOf(
                "<html><body>404 Not Found</body></html>\n",
                "BBS_TITLE=板\n<html>\n",
                "BBS_TITLE=板\nno equals\n",
                "BBS_TITLE=板\n=value\n",
                "BBS_TITLE=板\nBAD KEY=value\n",
                "BBS_TITLE=板\n \n",
                "BBS_TITLE=板\n\t\n",
                " BBS_TITLE=板\n",
            )

        for (input in inputs) {
            assertNull(input, parseText(input))
        }
    }

    @Test
    fun `行が1つもないときは、解析できなかったとする`() {
        assertNull(parseText(""))
        assertNull(parseText("\n"))
        assertNull(parseText("\n\n\r\n"))
    }

    @Test
    fun `空の行は読み飛ばす`() {
        assertEquals(SettingTxt("板"), parseText("\nBBS_TITLE=板\n\nA=b\n\n"))
    }

    @Test
    fun `1行が上限の文字数を超えたときだけ、解析できなかったとする`() {
        // 行末のCRも数える。
        assertEquals(SettingTxt("abcd"), SettingParser.parse(StringReader("BBS_TITLE=abcd\nX=1"), maxLineLength = 14))
        assertEquals(SettingTxt("abcd"), SettingParser.parse(StringReader("BBS_TITLE=abcd\r\nX=1"), maxLineLength = 15))
        assertNull(SettingParser.parse(StringReader("BBS_TITLE=abcd\r\nX=1"), maxLineLength = 14))
        assertNull(SettingParser.parse(StringReader("BBS_TITLE=abcde\nX=1"), maxLineLength = 14))
        assertNull(SettingParser.parse(StringReader("X=1\nBBS_TITLE=abcde"), maxLineLength = 14))
    }

    @Test
    fun `1行が上限を超えたら、それ以上読まない`() {
        val endless =
            object : Reader() {
                var charsRead = 0

                override fun read(
                    cbuf: CharArray,
                    off: Int,
                    len: Int,
                ): Int {
                    check(charsRead < 1_000_000) { "上限を超えたあとも読み続けている。" }
                    cbuf.fill('a', off, off + len)
                    charsRead += len
                    return len
                }

                override fun close() = Unit
            }

        assertNull(SettingParser.parse(endless, maxLineLength = 100))
    }

    @Test
    fun `読み込みの境目でCRとLFが分かれても行末として扱う`() {
        val text = "BBS_TITLE=板\r\nA=b\r\n"

        // 1 文字ずつ読むと、すべての CR と LF が別の読み込みになる。
        for (chunkSize in 1..4) {
            assertEquals("chunkSize=$chunkSize", SettingTxt("板"), SettingParser.parse(ChunkedReader(text, chunkSize)))
        }
    }

    @Test
    fun `改行がCRだけのときは、解析できなかったとする`() {
        assertNull(parseText("BBS_TITLE=やる夫板\rBBS_NONAME_NAME=名無し\r"))
        assertNull(parseText("BBS_TITLE=やる夫板\rBBS_NONAME_NAME=名無し"))
    }

    @Test
    fun `CRが行の途中にあるときは、解析できなかったとする`() {
        assertNull(parseText("A=b\rc\nBBS_TITLE=板\n"))
        assertNull(parseText("BBS_TITLE=板\r\r\n"))
    }
}
