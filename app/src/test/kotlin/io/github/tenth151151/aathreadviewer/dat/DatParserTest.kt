package io.github.tenth151151.aathreadviewer.dat

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.Reader
import java.io.StringReader

class DatParserTest {
    private fun parseText(text: String): DatThread = DatParser.parse(StringReader(text))

    private fun parseChunked(
        text: String,
        chunkSize: Int,
    ): DatThread = DatParser.parse(ChunkedReader(text, chunkSize))

    @Test
    fun `読み込みの境目でCRとLFが分かれても行末として扱う`() {
        val text = "a<>a@<>d1<>b1<>T\r\nb<>b@<>d2<>b2<>\r\n"
        val expected =
            listOf(
                Post.Readable(1, "a", "a@", "d1", "b1"),
                Post.Readable(2, "b", "b@", "d2", "b2"),
            )

        // 1 文字ずつ読むと、すべての CR と LF が別の読み込みになる。
        for (chunkSize in 1..4) {
            val thread = parseChunked(text, chunkSize)

            assertEquals("chunkSize=$chunkSize", "T", thread.title)
            assertEquals("chunkSize=$chunkSize", expected, thread.posts)
        }
    }

    @Test
    fun `読み込みの境目が欄の中の単独のCRの前後でもレスを分けない`() {
        val text = "a<>a@<>d1<>b\r1<>T\nb<>b@<>d2<>b2<>"
        val expected =
            listOf(
                Post.Readable(1, "a", "a@", "d1", "b\r1"),
                Post.Readable(2, "b", "b@", "d2", "b2"),
            )

        for (chunkSize in 1..4) {
            assertEquals("chunkSize=$chunkSize", expected, parseChunked(text, chunkSize).posts)
        }
    }

    @Test
    fun `改行のないまま終わる最後の行の末尾のCRも外す`() {
        for (chunkSize in 1..3) {
            val thread = parseChunked("a<>a@<>d1<>b1<>T\r", chunkSize)

            assertEquals("chunkSize=$chunkSize", "T", thread.title)
            assertEquals("chunkSize=$chunkSize", listOf(Post.Readable(1, "a", "a@", "d1", "b1")), thread.posts)
        }
    }

    @Test
    fun `読み込みの境目が末尾の空白だけの行の途中でも空行のレスを作らず途中の空行の番号を保つ`() {
        val row = "a<>a@<>d1<>b1<>T"
        val text = "$row\n\r\n \n$row\r\n\r\n　\n\r\r"
        val expected = parseText(text)

        assertEquals(
            listOf(
                Post.Readable(1, "a", "a@", "d1", "b1"),
                Post.Unreadable(2),
                Post.Unreadable(3),
                Post.Readable(4, "a", "a@", "d1", "b1"),
            ),
            expected.posts,
        )
        for (chunkSize in 1..5) {
            assertEquals("chunkSize=$chunkSize", expected, parseChunked(text, chunkSize))
        }
    }

    @Test
    fun `バッファより長い行も読める`() {
        val body = "あ".repeat(50_000)

        val thread = parseText("a<>a@<>d1<>$body<>T\nb<>b@<>d2<>b2<>")

        assertEquals(body, (thread.posts[0] as Post.Readable).body)
        assertEquals(2, thread.posts.size)
    }

    @Test
    fun `通常の1行を4項目に分けて1番のレスにできる`() {
        val text = "名無しさん<>sage<>2026/10/11(日) 12:34:56.78 ID:abcd1234<> 本文です <>"

        val thread = parseText(text)

        assertEquals(
            listOf(
                Post.Readable(
                    number = 1,
                    name = "名無しさん",
                    mail = "sage",
                    dateAndId = "2026/10/11(日) 12:34:56.78 ID:abcd1234",
                    body = "本文です",
                ),
            ),
            thread.posts,
        )
    }

    @Test
    fun `本文のリンクのタグを外して文字を残す`() {
        val thread =
            parseText(
                "a<>a@<>d1<><a href=\"../test/read.cgi/x/1/1\" target=\"_blank\">リンク</a>のあと<>",
            )

        assertEquals(
            listOf(Post.Readable(1, "a", "a@", "d1", "リンクのあと")),
            thread.posts,
        )
    }

    @Test
    fun `本文の太字のタグを外して文字を残す`() {
        val thread = parseText("a<>a@<>d1<><b>太字</b><>")

        assertEquals(
            listOf(Post.Readable(1, "a", "a@", "d1", "太字")),
            thread.posts,
        )
    }

    @Test
    fun `本文のbrタグとほかのタグが混ざっていても改行を残してタグを外す`() {
        val thread = parseText("a<>a@<>d1<><b>1行目</b><br>2行目<>")

        assertEquals(
            listOf(Post.Readable(1, "a", "a@", "d1", "1行目\n2行目")),
            thread.posts,
        )
    }

    @Test
    fun `名前のタグを外して文字を残す`() {
        val thread = parseText("名無し</b>◆abc<b><>a@<>d1<>本文<>")

        assertEquals(
            listOf(Post.Readable(1, "名無し◆abc", "a@", "d1", "本文")),
            thread.posts,
        )
    }

    @Test
    fun `本文の名前つきの文字参照を文字に戻す`() {
        val thread = parseText("a<>a@<>d1<>&gt;&gt;1 &lt;&amp;&quot;&hearts;&copy;<>")

        assertEquals(
            listOf(Post.Readable(1, "a", "a@", "d1", ">>1 <&\"♥©")),
            thread.posts,
        )
    }

    @Test
    fun `本文の数値の文字参照を10進数も16進数も文字に戻す`() {
        val thread = parseText("a<>a@<>d1<>&hearts;&#9829;&#x2665;<>")

        assertEquals(
            listOf(Post.Readable(1, "a", "a@", "d1", "♥♥♥")),
            thread.posts,
        )
    }

    @Test
    fun `文字参照は2重に戻さない`() {
        val thread = parseText("a<>a@<>d1<>&amp;lt;<>")

        assertEquals(
            listOf(Post.Readable(1, "a", "a@", "d1", "&lt;")),
            thread.posts,
        )
    }

    @Test
    fun `文字参照で戻した山括弧はタグとして外さない`() {
        val thread = parseText("a<>a@<>d1<>&lt;b&gt;太字&lt;/b&gt;<>")

        assertEquals(
            listOf(Post.Readable(1, "a", "a@", "d1", "<b>太字</b>")),
            thread.posts,
        )
    }

    @Test
    fun `名前の文字参照を文字に戻す`() {
        val thread = parseText("名無し&amp;<>a@<>d1<>本文<>")

        assertEquals(
            listOf(Post.Readable(1, "名無し&", "a@", "d1", "本文")),
            thread.posts,
        )
    }

    @Test
    fun `本文のbrタグを改行にする`() {
        val thread = parseText("a<>a@<>d1<>1行目<br>2行目<br>3行目<>")

        assertEquals(
            listOf(Post.Readable(1, "a", "a@", "d1", "1行目\n2行目\n3行目")),
            thread.posts,
        )
    }

    @Test
    fun `複数行は行の順番を1からのレス番号にする`() {
        val text = "a<>a@<>d1<>b1<>\nb<>b@<>d2<>b2<>\nc<>c@<>d3<>b3<>"

        val thread = parseText(text)

        assertEquals(listOf(1, 2, 3), thread.posts.map { it.number })
        assertEquals(
            listOf("b1", "b2", "b3"),
            thread.posts.map { (it as Post.Readable).body },
        )
    }

    @Test
    fun `タイトルは1行目の5つ目の欄から取る`() {
        val text = "a<>a@<>d1<>b1<>スレのタイトル\nb<>b@<>d2<>b2<>"

        val thread = parseText(text)

        assertEquals("スレのタイトル", thread.title)
    }

    @Test
    fun `タイトルの文字参照を文字に戻す`() {
        val thread = parseText("a<>a@<>d1<>b1<>【AA】A&amp;B &gt; C")

        assertEquals("【AA】A&B > C", thread.title)
    }

    @Test
    fun `タイトルのタグを外して文字を残す`() {
        val thread = parseText("a<>a@<>d1<>b1<><b>太字</b>のタイトル")

        assertEquals("太字のタイトル", thread.title)
    }

    @Test
    fun `2行目以降の5つ目の欄はタイトルにしない`() {
        val text = "a<>a@<>d1<>b1<>\nb<>b@<>d2<>b2<>別の欄"

        val thread = parseText(text)

        assertNull(thread.title)
    }

    @Test
    fun `1行目の5つ目の欄が空ならタイトルはない`() {
        val text = "a<>a@<>d1<>b1<>"

        val thread = parseText(text)

        assertNull(thread.title)
    }

    @Test
    fun `1行目にタイトルの欄がなければタイトルはない`() {
        val text = "a<>a@<>d1<>b1"

        val thread = parseText(text)

        assertNull(thread.title)
    }

    @Test
    fun `欄が足りない行は読めなかったレスになり番号を保つ`() {
        val text = "a<>a@<>d1<>b1<>T\nこわれた行<>だけ\nc<>c@<>d3<>b3<>"

        val thread = parseText(text)

        assertEquals(
            listOf(
                Post.Readable(1, "a", "a@", "d1", "b1"),
                Post.Unreadable(2),
                Post.Readable(3, "c", "c@", "d3", "b3"),
            ),
            thread.posts,
        )
    }

    @Test
    fun `1行目が読めないときはタイトルがなく2行目以降は読める`() {
        val text = "こわれた行\nb<>b@<>d2<>b2<>"

        val thread = parseText(text)

        assertNull(thread.title)
        assertEquals(
            listOf(Post.Unreadable(1), Post.Readable(2, "b", "b@", "d2", "b2")),
            thread.posts,
        )
    }

    @Test
    fun `空行は読めなかったレスになる`() {
        val text = "a<>a@<>d1<>b1<>\n\nc<>c@<>d3<>b3<>"

        val thread = parseText(text)

        assertEquals(listOf(1, 2, 3), thread.posts.map { it.number })
        assertEquals(Post.Unreadable(2), thread.posts[1])
    }

    @Test
    fun `末尾の改行で空のレスを作らない`() {
        val text = "a<>a@<>d1<>b1<>T\nb<>b@<>d2<>b2<>\n"

        val thread = parseText(text)

        assertEquals(listOf(1, 2), thread.posts.map { it.number })
    }

    @Test
    fun `CRLFの行末でも欄に改行の文字が残らない`() {
        val text = "a<>a@<>d1<>b1<>T\r\nb<>b@<>d2<>b2<>\r\n"

        val thread = parseText(text)

        assertEquals("T", thread.title)
        assertEquals(
            listOf(
                Post.Readable(1, "a", "a@", "d1", "b1"),
                Post.Readable(2, "b", "b@", "d2", "b2"),
            ),
            thread.posts,
        )
    }

    @Test
    fun `空の文字列はタイトルもレスもない`() {
        val thread = parseText("")

        assertEquals(DatThread(title = null, posts = emptyList()), thread)
    }

    @Test
    fun `1行も読めないdatは読めたレスがなく全部読めなかったレスになる`() {
        val thread = parseText("こわれた\nこわれた")

        assertEquals(listOf(Post.Unreadable(1), Post.Unreadable(2)), thread.posts)
        assertNull(thread.title)
    }

    @Test
    fun `欄がちょうど3つの行は読めなかったレスになる`() {
        val thread = parseText("a<>a@<>d1")

        assertEquals(listOf(Post.Unreadable(1)), thread.posts)
    }

    @Test
    fun `欄がちょうど4つの行はタイトルの欄がなくても読めたレスになる`() {
        val thread = parseText("a<>a@<>d1<>b1")

        assertEquals(listOf(Post.Readable(1, "a", "a@", "d1", "b1")), thread.posts)
    }

    @Test
    fun `6つ目以降の欄は無視して5つ目までで読む`() {
        val thread = parseText("a<>a@<>d1<>b1<>T<>余分1<>余分2")

        assertEquals("T", thread.title)
        assertEquals(listOf(Post.Readable(1, "a", "a@", "d1", "b1")), thread.posts)
    }

    @Test
    fun `末尾の改行が2つ続いても空行のレスを作らない`() {
        val thread = parseText("a<>a@<>d1<>b1<>T\n\n")

        assertEquals(listOf(Post.Readable(1, "a", "a@", "d1", "b1")), thread.posts)
    }

    @Test
    fun `末尾のCRLFの空行は空行のレスを作らない`() {
        val thread = parseText("a<>a@<>d1<>b1<>T\r\n\r\n")

        assertEquals(listOf(Post.Readable(1, "a", "a@", "d1", "b1")), thread.posts)
    }

    @Test
    fun `CRLFの改行だけの文字列はレスもタイトルもない`() {
        val thread = parseText("\r\n")

        assertEquals(DatThread(title = null, posts = emptyList()), thread)
    }

    @Test
    fun `途中のCRLFの空行は読めなかったレスになり番号を保つ`() {
        val thread = parseText("a<>a@<>d1<>b1<>\r\n\r\nc<>c@<>d3<>b3<>\r\n")

        assertEquals(
            listOf(
                Post.Readable(1, "a", "a@", "d1", "b1"),
                Post.Unreadable(2),
                Post.Readable(3, "c", "c@", "d3", "b3"),
            ),
            thread.posts,
        )
    }

    @Test
    fun `改行だけの文字列はレスもタイトルもない`() {
        val thread = parseText("\n")

        assertEquals(DatThread(title = null, posts = emptyList()), thread)
    }

    @Test
    fun `欄の中の単独のCRでレスを分けない`() {
        val text = "a<>a@<>d1<>b\r1<>T\nb<>b@<>d2<>b2<>"

        val thread = parseText(text)

        assertEquals(
            listOf(
                Post.Readable(1, "a", "a@", "d1", "b\r1"),
                Post.Readable(2, "b", "b@", "d2", "b2"),
            ),
            thread.posts,
        )
    }

    @Test
    fun `1行目の5つ目の欄が空白だけならタイトルはない`() {
        val thread = parseText("a<>a@<>d1<>b1<> ")

        assertNull(thread.title)
    }

    @Test
    fun `タグを外したあとに空白だけになるタイトルはタイトルがない`() {
        assertNull(parseText("a<>a@<>d1<>b1<><b></b>").title)
        assertNull(parseText("a<>a@<>d1<>b1<><b> </b>").title)
    }

    @Test
    fun `文字参照を戻したあとに空白だけになるタイトルはタイトルがない`() {
        assertNull(parseText("a<>a@<>d1<>b1<>&#32;").title)
    }

    @Test
    fun `空白以外を含むタイトルは前後の空白をそのまま持つ`() {
        val thread = parseText("a<>a@<>d1<>b1<> T ")

        assertEquals(" T ", thread.title)
    }

    @Test
    fun `末尾が空白だけの行で終わるときはその行を捨てる`() {
        val row = "a<>a@<>d1<>b1<>T"
        val expected = listOf(Post.Readable(1, "a", "a@", "d1", "b1"))

        assertEquals(expected, parseText("$row\n \n").posts)
        assertEquals(expected, parseText("$row\n\t").posts)
    }

    @Test
    fun `途中の空白だけの行は読めなかったレスになり番号を保つ`() {
        val row = "a<>a@<>d1<>b1<>T"

        val thread = parseText("$row\n \n$row\n")

        assertEquals(
            listOf(
                Post.Readable(1, "a", "a@", "d1", "b1"),
                Post.Unreadable(2),
                Post.Readable(3, "a", "a@", "d1", "b1"),
            ),
            thread.posts,
        )
    }

    private fun bodyOf(rawBody: String): String {
        val post = parseText("n<>m<>d<>$rawBody<>T").posts.single() as Post.Readable
        return post.body
    }

    @Test
    fun `本文のbrの前後と両端に足された空白を1つずつ取り除く`() {
        assertEquals("1行目\n2行目", bodyOf(" 1行目 <br> 2行目 "))
    }

    @Test
    fun `本文に足された空白がないときは何もしない`() {
        assertEquals("1行目\n2行目", bodyOf("1行目<br>2行目"))
    }

    @Test
    fun `brの後ろの空白が複数のときは1つだけ取り除く`() {
        assertEquals("1行目\n  AA", bodyOf(" 1行目 <br>   AA "))
    }

    @Test
    fun `本文の先頭の空白が複数のときは1つだけ取り除く`() {
        assertEquals("  AA\n2行目", bodyOf("   AA <br> 2行目 "))
    }

    @Test
    fun `本文の先頭の全角の空白は取り除かない`() {
        assertEquals("　全角\n2行目", bodyOf("　全角 <br> 2行目 "))
    }

    @Test
    fun `片側だけに空白があるときはその1つだけを取り除く`() {
        assertEquals("1行目\n2行目", bodyOf("1行目 <br>2行目"))
    }

    @Test
    fun `空行の前後に足された空白を取り除いて空行を残す`() {
        assertEquals("a\n\nb", bodyOf(" a <br>  <br> b "))
    }

    @Test
    fun `名前の空白は取り除かない`() {
        val post = parseText(" 名無し <>m<>d<>b<>T").posts.single() as Post.Readable

        assertEquals(" 名無し ", post.name)
    }

    @Test
    fun `範囲を超えた数値の文字参照があっても、その欄だけ戻さずにスレッド全体を読める`() {
        val text =
            listOf(
                "名無し&#1114112;<>m<>d<> <b>a</b>&gt;&#1114112;<br>x <>T",
                "名無し<>m<>d<> &gt;&#x110000; <>",
                "名無し&lt;<>m<>d<> &gt;&gt;1 <>",
            ).joinToString("\n")

        val posts = parseText(text).posts.map { it as Post.Readable }

        assertEquals("名無し&#1114112;", posts[0].name)
        assertEquals("a&gt;&#1114112;\nx", posts[0].body)
        assertEquals("&gt;&#x110000;", posts[1].body)
        assertEquals("名無し<", posts[2].name)
        assertEquals(">>1", posts[2].body)
    }

    /** 読んだ文字数を数える、終わりのない [Reader]。最初の読み込みで [prefix] を返し、そのあとは `a` を返し続ける。 */
    private class EndlessReader(
        private var prefix: String = "",
    ) : Reader() {
        var totalRead = 0L

        override fun read(
            cbuf: CharArray,
            off: Int,
            len: Int,
        ): Int {
            if (prefix.isNotEmpty()) {
                val count = minOf(len, prefix.length)
                prefix.toCharArray(cbuf, off, 0, count)
                prefix = prefix.substring(count)
                totalRead += count
                return count
            }
            cbuf.fill('a', off, off + len)
            totalRead += len
            return len
        }

        override fun close() = Unit
    }

    @Test
    fun `上限ちょうどの長さの行は読める`() {
        val line = "a".repeat(20)

        val thread = DatParser.parse(ChunkedReader(line, 7), maxLineLength = 20)

        assertEquals(1, thread.posts.size)
        assertTrue(thread.posts[0] is Post.Unreadable)
    }

    @Test
    fun `行末のCRは行の長さに数えるので上限ちょうどの本文とCRは上限を超える`() {
        assertThrows(LineTooLongException::class.java) {
            DatParser.parse(StringReader("a".repeat(20) + "\r\n"), maxLineLength = 20)
        }
        DatParser.parse(StringReader("a".repeat(19) + "\r\n"), maxLineLength = 20)
    }

    @Test
    fun `上限を1文字超える行は例外になる`() {
        assertThrows(LineTooLongException::class.java) {
            DatParser.parse(ChunkedReader("a".repeat(21), 7), maxLineLength = 20)
        }
        assertThrows(LineTooLongException::class.java) {
            DatParser.parse(StringReader("a".repeat(21) + "\nb"), maxLineLength = 20)
        }
    }

    @Test
    fun `上限を超えた行は2行目以降でも例外になる`() {
        assertThrows(LineTooLongException::class.java) {
            DatParser.parse(ChunkedReader("a<>b<>c<>d<>t\n" + "a".repeat(21), 5), maxLineLength = 20)
        }
    }

    @Test
    fun `上限を超えたら終わりのない入力でも読むのをやめる`() {
        val reader = EndlessReader()

        assertThrows(LineTooLongException::class.java) { DatParser.parse(reader, maxLineLength = 20) }
        assertTrue(reader.totalRead <= 8 * 1024)
    }

    @Test
    fun `既定の上限は1024かける1024文字でちょうどの行は読め1文字超えると失敗する`() {
        DatParser.parse(StringReader("a".repeat(1024 * 1024)))
        assertThrows(LineTooLongException::class.java) {
            DatParser.parse(StringReader("a".repeat(1024 * 1024 + 1)))
        }
    }

    private fun titleOf(text: String): String? = DatParser.parseTitle(StringReader(text))

    @Test
    fun `タイトルだけを取る関数は、1行目の5つ目の欄を、タグを外し文字参照を戻して返す`() {
        assertEquals("a & b", titleOf("n<>m<>d<>body<>a &amp; <b>b</b>\nx<>x<>x<>x<>other\n"))
    }

    @Test
    fun `タイトルだけを取る関数は、行末のCRを外し、読み込みの境目が分かれても同じタイトルを返す`() {
        for (chunkSize in 1..4) {
            assertEquals("chunkSize=$chunkSize", "T", DatParser.parseTitle(ChunkedReader("n<>m<>d<>b<>T\r\nz\n", chunkSize)))
        }
    }

    @Test
    fun `タイトルだけを取る関数は、欄がないとき、空白だけのとき、空の入力のときにnullを返す`() {
        assertNull(titleOf("n<>m<>d<>b\n"))
        assertNull(titleOf("n<>m<>d<>b<>   \n"))
        assertNull(titleOf("n<>m<>d<>b<>&#32;<b></b>\n"))
        assertNull(titleOf("\nn<>m<>d<>b<>T\n"))
        assertNull(titleOf(""))
    }

    @Test
    fun `タイトルだけを取る関数は、改行で終わらない1行目からもタイトルを取る`() {
        assertEquals("T", titleOf("n<>m<>d<>b<>T"))
    }

    @Test
    fun `タイトルだけを取る関数は、同じ入力で解析したタイトルと同じものを返す`() {
        val texts =
            listOf(
                "n<>m<>d<>b<>T\nn<>m<>d<>b<>U\n",
                "n<>m<>d<>b<> a &lt; b \n",
                "n<>m<>d<>b<>\n",
                "n<>m<>d<>b\nn<>m<>d<>b<>U\n",
                "",
                "\n\n",
            )
        for (text in texts) {
            assertEquals(text, DatParser.parse(StringReader(text)).title, titleOf(text))
        }
    }

    @Test
    fun `タイトルだけを取る関数は、1行目が上限を超えたら例外にし、ちょうどなら読める`() {
        assertThrows(LineTooLongException::class.java) {
            DatParser.parseTitle(StringReader("a".repeat(21) + "\n"), maxLineLength = 20)
        }
        assertThrows(LineTooLongException::class.java) {
            DatParser.parseTitle(StringReader("a".repeat(21)), maxLineLength = 20)
        }
        assertNull(DatParser.parseTitle(StringReader("a".repeat(20)), maxLineLength = 20))
    }

    @Test
    fun `タイトルだけを取る関数は、2行目以降を解析せず、上限を超える2行目があってもタイトルを返す`() {
        assertEquals("T", DatParser.parseTitle(ChunkedReader("n<>m<>d<>b<>T\n" + "a".repeat(100), 5), maxLineLength = 20))
    }

    @Test
    fun `タイトルだけを取る関数は、1行目が終わったら読むのをやめる`() {
        val reader = EndlessReader("n<>m<>d<>b<>T\n")

        assertEquals("T", DatParser.parseTitle(reader))
        assertTrue(reader.totalRead <= 8 * 1024)
    }

    @Test
    fun `タイトルだけを取る関数は、終わりのない1行目を上限で読むのをやめる`() {
        val reader = EndlessReader()

        assertThrows(LineTooLongException::class.java) { DatParser.parseTitle(reader, maxLineLength = 20) }
        assertTrue(reader.totalRead <= 8 * 1024)
    }
}
