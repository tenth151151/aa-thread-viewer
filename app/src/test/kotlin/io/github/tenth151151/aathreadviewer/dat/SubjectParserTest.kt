package io.github.tenth151151.aathreadviewer.dat

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.StringReader

class SubjectParserTest {
    private fun parseText(
        text: String,
        maxLineLength: Int = 64 * 1024,
    ): List<SubjectEntry>? = SubjectParser.parse(StringReader(text), maxLineLength)

    @Test
    fun `各行からキーとタイトルとレス数を、行の順に取り出す`() {
        val entries = parseText("1700000001.dat<>first (3)\n1700000002.dat<>second (120)\n")

        assertEquals(
            listOf(
                SubjectEntry(key = "1700000001", title = "first", responseCount = 3),
                SubjectEntry(key = "1700000002", title = "second", responseCount = 120),
            ),
            entries,
        )
    }

    @Test
    fun `最後の行のあとの改行は、なくても受ける`() {
        assertEquals(listOf(SubjectEntry("1", "a", 1)), parseText("1.dat<>a (1)"))
    }

    @Test
    fun `行末のCRは外す`() {
        assertEquals(listOf(SubjectEntry("1", "a", 1), SubjectEntry("2", "b", 2)), parseText("1.dat<>a (1)\r\n2.dat<>b (2)\r\n"))
    }

    @Test
    fun `行の途中のCRを含む行があるときは、ファイル全体を解析できなかったとする`() {
        assertNull(parseText("1.dat<>a\rb (1)\n"))
        assertNull(parseText("1.dat<>a (1)\n2.dat<>b\rc (2)\n"))
    }

    @Test
    fun `CRだけで改行した中身は、解析できなかったとする`() {
        assertNull(parseText("1.dat<>a (1)\r2.dat<>b (2)"))
    }

    @Test
    fun `行末のCRが2つ続くときは、1つ外した残りのCRが行の途中にあるので、解析できなかったとする`() {
        assertNull(parseText("1.dat<>a (1)\r\r\n"))
    }

    @Test
    fun `中身が空のときは、空の一覧として解析できたものとする`() {
        assertEquals(emptyList<SubjectEntry>(), parseText(""))
    }

    @Test
    fun `空行が1つでもあれば、ファイル全体を不正とする`() {
        assertNull(parseText("\n"))
        assertNull(parseText("1.dat<>a (1)\n\n2.dat<>b (2)\n"))
        assertNull(parseText("1.dat<>a (1)\n\n"))
        assertNull(parseText("\n1.dat<>a (1)\n"))
    }

    @Test
    fun `形に当たらない行が1つでもあれば、ファイル全体を不正とする`() {
        assertNull(parseText("1.dat<>a (1)\nbroken\n"))
        assertNull(parseText("x.dat<>a (1)\n"))
        assertNull(parseText("1.txt<>a (1)\n"))
        assertNull(parseText(".dat<>a (1)\n"))
        assertNull(parseText("1.dat<>a\n"))
        assertNull(parseText("1.dat<>a (x)\n"))
        assertNull(parseText("1.dat<>a (1) \n"))
        assertNull(parseText("1.dat a (1)\n"))
    }

    @Test
    fun `Intに収まらないレス数は不正とし、収まる最大の値は受ける`() {
        assertEquals(listOf(SubjectEntry("1", "a", Int.MAX_VALUE)), parseText("1.dat<>a (2147483647)\n"))
        assertNull(parseText("1.dat<>a (2147483648)\n"))
    }

    @Test
    fun `キーは数字の文字列のまま持ち、桁数で溢れない`() {
        val key = "123456789012345678901234567890"

        assertEquals(listOf(SubjectEntry(key, "a", 1)), parseText("$key.dat<>a (1)\n"))
    }

    @Test
    fun `タイトルは最初の山括弧の組のあとから、行末の空白とカッコの数字の前までで、中のカッコの数字は残す (中の山括弧の組はタグとして外れる)`() {
        assertEquals(listOf(SubjectEntry("1", "ab (2) c", 5)), parseText("1.dat<>a<>b (2) c (5)\n"))
    }

    @Test
    fun `タイトルが空のときは、空の文字列のまま持つ`() {
        assertEquals(listOf(SubjectEntry("1", "", 5)), parseText("1.dat<> (5)\n"))
    }

    @Test
    fun `タイトルは、タグを外してから文字参照を1回だけ戻す`() {
        assertEquals("ac", parseText("1.dat<>a<b>c</b> (1)\n")!!.single().title)
        assertEquals("<b>x</b>", parseText("1.dat<>&lt;b&gt;x&lt;/b&gt; (1)\n")!!.single().title)
        assertEquals("&lt;", parseText("1.dat<>&amp;lt; (1)\n")!!.single().title)
        assertEquals("x", parseText("1.dat<><i>x</i> (1)\n")!!.single().title)
    }

    @Test
    fun `範囲を超える数値の文字参照は、戻さずに残す`() {
        assertEquals("&#99999999999;", parseText("1.dat<>&#99999999999; (1)\n")!!.single().title)
    }

    @Test
    fun `1行が上限を超えたときは不正とし、上限ちょうどは受ける`() {
        val line = "1.dat<>a (1)"

        assertEquals(listOf(SubjectEntry("1", "a", 1)), parseText("$line\n", maxLineLength = line.length))
        assertNull(parseText("$line\n", maxLineLength = line.length - 1))
        assertNull(parseText(line, maxLineLength = line.length - 1))
    }

    @Test
    fun `行末のCRも、1行の長さに数える`() {
        val line = "1.dat<>a (1)"

        assertNull(parseText("$line\r\n", maxLineLength = line.length))
        assertEquals(listOf(SubjectEntry("1", "a", 1)), parseText("$line\r\n", maxLineLength = line.length + 1))
    }

    @Test
    fun `読み込みの境目がどこにあっても、同じ結果になる`() {
        val text = "1.dat<>あ (1)\r\n2.dat<>い (22)\n3.dat<>う (3)\n"
        val expected = listOf(SubjectEntry("1", "あ", 1), SubjectEntry("2", "い", 22), SubjectEntry("3", "う", 3))

        for (chunkSize in 1..text.length) {
            assertEquals("chunkSize=$chunkSize", expected, SubjectParser.parse(ChunkedReader(text, chunkSize)))
        }
    }
}
