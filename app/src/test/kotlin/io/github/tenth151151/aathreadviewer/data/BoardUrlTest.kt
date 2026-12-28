package io.github.tenth151151.aathreadviewer.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BoardUrlTest {
    private fun board(input: String): BoardUrl {
        val result = BoardUrl.parse(input)
        assertTrue("$input -> $result", result is BoardUrlResult.Valid)
        return (result as BoardUrlResult.Valid).board
    }

    @Test
    fun `末尾のスラッシュとindexのhtmlの有無の違いをそろえる`() {
        val expected = "https://example.com/board/"

        assertEquals(expected, board("https://example.com/board").value)
        assertEquals(expected, board("https://example.com/board/").value)
        assertEquals(expected, board("https://example.com/board/index.html").value)
    }

    @Test
    fun `httpsではないURLは足せない理由を返す`() {
        assertEquals(BoardUrlResult.NotHttps, BoardUrl.parse("http://example.com/board/"))
        assertEquals(BoardUrlResult.NotHttps, BoardUrl.parse("ftp://example.com/board/"))
    }

    @Test
    fun `前後の空白を捨て、スキームとホストを小文字にし、パスの大文字小文字は変えない`() {
        assertEquals("https://example.com/Board/", board("  HTTPS://Example.COM/Board/\n").value)
    }

    @Test
    fun `ポートは443か指定なしなら書かず、それ以外は残す`() {
        assertEquals("https://example.com/b/", board("https://example.com:443/b/").value)
        assertEquals("https://example.com:8443/b/", board("https://example.com:8443/b/").value)
    }

    @Test
    fun `クエリとフラグメントは捨てる`() {
        assertEquals("https://example.com/b/", board("https://example.com/b/?a=1#top").value)
        assertEquals("https://example.com/b/", board("https://example.com/b/index.html?a=1").value)
    }

    @Test
    fun `URLとして読めないものと、板のディレクトリがないものと、ユーザー情報があるものは読めない`() {
        val inputs =
            listOf(
                "",
                "   ",
                "example.com/b/",
                "https:example.com/b/",
                "https://",
                "https:///b/",
                "https://example.com",
                "https://example.com/",
                "https://example.com/index.html",
                "https://example.com?x=1",
                "https://example.com/b c/",
                "https://example.com\\b/",
                "https://user@example.com/b/",
                "https://@example.com/b/",
                "https://example.com:99999/b/",
                "https://example.com:0/b/",
            )

        for (input in inputs) {
            assertEquals(input, BoardUrlResult.Unreadable, BoardUrl.parse(input))
        }
    }

    @Test
    fun `ホストに使えない文字や、空のラベルや、ドットで始まるホストは読めない`() {
        val inputs =
            listOf(
                "https://exa_mple.com/b/",
                "https://[::1]/b/",
                "https://[2001:db8::1]:8443/b/",
                "https://exa%6dple.com/b/",
                "https://日本.example/b/",
                "https://../b/",
                "https://./b/",
                "https://.x/b/",
                "https://a..b/b/",
                "https://example.com./b/",
            )

        for (input in inputs) {
            assertEquals(input, BoardUrlResult.Unreadable, BoardUrl.parse(input))
        }
    }

    @Test
    fun `板のパスに空のセグメントや、ドットや、ドットで始まる名前や、パーセントエンコーディングがあると読めない`() {
        val inputs =
            listOf(
                "https://example.com/b//c/",
                "https://example.com/b//",
                "https://example.com//b/",
                "https://example.com/./b/",
                "https://example.com/../b/",
                "https://example.com/b/..",
                "https://example.com/b/../",
                "https://example.com/b/../index.html",
                "https://example.com/.claude/",
                "https://example.com/b/.hidden/",
                "https://example.com/a%2Fb/",
                "https://example.com/a%2fb/",
                "https://example.com/%2e%2e/",
                "https://example.com/%62/",
                "https://example.com/b/%2E%2E/index.html",
            )

        for (input in inputs) {
            assertEquals(input, BoardUrlResult.Unreadable, BoardUrl.parse(input))
        }
    }

    @Test
    fun `セグメントにドットを含む普通の名前と、小文字のindexのhtml以外の名前は板の名前として扱う`() {
        assertEquals("https://example.com/b/c/", board("https://example.com/b/c").value)
        assertEquals("https://example.com/a.b/", board("https://example.com/a.b/").value)
        assertEquals("https://example.com/a_b-C/", board("https://example.com/a_b-C/").value)
        assertEquals("https://example.com/b/index.htm/", board("https://example.com/b/index.htm").value)
        assertEquals("https://example.com/b/INDEX.HTML/", board("https://example.com/b/INDEX.HTML/").value)
        assertEquals("https://example.com/b/index.html/", board("https://example.com/b/index.html/").value)
    }

    @Test
    fun `SETTING_TXTのURLは、そろえたURLの後ろにSETTING_TXTを付けたものになる`() {
        assertEquals("https://example.com/b/SETTING.TXT", board("https://example.com/b/index.html").settingUrl)
        assertEquals("https://example.com:8443/b/c/SETTING.TXT", board("https://Example.com:8443/b/c").settingUrl)
    }

    @Test
    fun `subject_txtのURLは、そろえたURLの後ろにsubject_txtを付けたものになる`() {
        assertEquals("https://example.com/b/subject.txt", board("https://example.com/b/index.html").subjectUrl)
        assertEquals("https://example.com:8443/b/c/subject.txt", board("https://Example.com:8443/b/c").subjectUrl)
    }

    @Test
    fun `最後のディレクトリ名は、そろえたURLの最後のセグメントになる`() {
        assertEquals("b", board("https://example.com/b/index.html").lastDirectoryName)
        assertEquals("c", board("https://example.com/b/c/").lastDirectoryName)
    }

    @Test
    fun `ディレクトリの名前は、ホストと、443以外のポートと、パスのセグメントから作る`() {
        assertEquals("example.com~b", board("https://Example.com/b/index.html").directoryName)
        assertEquals("example.com~b~c", board("https://example.com:443/b/c").directoryName)
        assertEquals("example.com_8443~b", board("https://example.com:8443/b/").directoryName)
    }

    @Test
    fun `そろえたURLをもう一度読むと、同じURLと同じディレクトリの名前になる`() {
        val inputs =
            listOf(
                "https://Example.com/b/index.html",
                "https://example.com:443/b/c",
                "https://example.com:8443/b/",
                "https://h/b/SETTING.TXT/",
                "https://a.b.c/b.c/d/",
            )

        for (input in inputs) {
            val first = board(input)
            val second = board(first.value)

            assertEquals(input, first.value, second.value)
            assertEquals(input, first.directoryName, second.directoryName)
        }
    }

    @Test
    fun `別の板のディレクトリの名前はぶつからない`() {
        val inputs =
            listOf(
                "https://h/b/",
                "https://h/b/c/",
                "https://h/b/SETTING.TXT/",
                "https://h/a_b/",
                "https://h/a/b/",
                "https://h/a-b/",
                "https://h/8443_b/",
                "https://h/b-8443/",
                "https://h8443.x/b/",
                "https://h:8443/b/",
                "https://h:8080/b/",
                "https://h/B/",
            )

        val names = inputs.map { board(it).directoryName }

        assertEquals(names.toString(), names.size, names.toSet().size)
    }

    @Test
    fun `ディレクトリの名前は、filesDirの外に出ず、隠しファイルにならず、1つの名前になる`() {
        val inputs =
            listOf(
                "https://h/b/",
                "https://H.EXAMPLE:8443/Board/index.html",
                "https://a.b.c/b.c/d/",
                "https://h/-b/",
                "https://h/b/index.html/",
                "https://h/b/SETTING.TXT/",
            )
        val unreadable =
            listOf(
                "https://../b/",
                "https://h/../b/",
                "https://h/b/../..",
                "https://h/%2e%2e/",
                "https://h/a%2F..%2Fb/",
                "https://h/.claude/",
                "https://.h/b/",
                "https://-h/b/",
            )

        for (input in inputs) {
            val name = board(input).directoryName
            assertTrue("$input -> $name", name.matches(Regex("[a-z0-9-][A-Za-z0-9_.~-]*")))
            assertTrue("$input -> $name", name != "." && name != "..")
        }
        for (input in unreadable) {
            assertEquals(input, BoardUrlResult.Unreadable, BoardUrl.parse(input))
        }
    }

    @Test
    fun `ディレクトリの名前が255文字までなら読め、256文字からは読めない`() {
        val prefix = "example.com~"
        val atLimit = "a".repeat(255 - prefix.length)

        assertEquals(255, board("https://example.com/$atLimit/").directoryName.length)
        assertEquals(BoardUrlResult.Unreadable, BoardUrl.parse("https://example.com/${atLimit}a/"))
    }

    @Test
    fun `スレッドのURLは板として足せない`() {
        val inputs =
            listOf(
                "https://example.com/test/read.cgi/board/1234567890/",
                "https://example.com/test/read.cgi/board/1234567890",
                "https://example.com/read.cgi/board/",
            )

        for (input in inputs) {
            assertEquals(input, BoardUrlResult.Unreadable, BoardUrl.parse(input))
        }
    }

    @Test
    fun `スレッドのキーからdatのURLを作る`() {
        assertEquals("https://example.com/board/dat/1700000001.dat", board("https://example.com/board").datUrl("1700000001"))
        assertEquals("https://example.com:8443/a/b/dat/42.dat", board("https://example.com:8443/a/b/index.html").datUrl("42"))
    }

    private fun boardForAdding(input: String): BoardUrl {
        val result = BoardUrl.parseForAdding(input)
        assertTrue("$input -> $result", result is BoardUrlResult.Valid)
        return (result as BoardUrlResult.Valid).board
    }

    @Test
    fun `足すときは、read_cgiとr_cgiのスレッドのURLから、キーの後ろを捨てて板のURLを補う`() {
        val suffixes =
            listOf("", "/", "/l50", "/1-100", "/128-", "/1,3-5", "//", "/.hidden/%2e%2e", "?a=1", "/?a=1#top", "/l50#top")

        for (cgi in listOf("read.cgi", "r.cgi")) {
            for (suffix in suffixes) {
                val input = "https://example.com/test/$cgi/board/1234567890$suffix"
                val board = boardForAdding(input)

                assertEquals(input, "https://example.com/board/", board.value)
                assertEquals(input, "example.com~board", board.directoryName)
            }
        }
    }

    @Test
    fun `足すときは、CGIのディレクトリの手前を残し、CGIのディレクトリの名前はtestに限らない`() {
        assertEquals("https://example.com/a/board/", boardForAdding("https://example.com/a/test/read.cgi/board/1234567890/").value)
        assertEquals("https://example.com/a/b/board/", boardForAdding("https://example.com/a/b/bbs-cgi/r.cgi/board/1234567890").value)
    }

    @Test
    fun `足すときは、スレッドのURLのホストとポートを、板のURLと同じようにそろえる`() {
        assertEquals(
            "https://example.com/Board/",
            boardForAdding("  HTTPS://Example.COM:443/test/read.cgi/Board/1234567890/\n").value,
        )
        val board = boardForAdding("https://example.com:8443/test/r.cgi/board/1234567890/")

        assertEquals("https://example.com:8443/board/", board.value)
        assertEquals("example.com_8443~board", board.directoryName)
    }

    private fun assertUnreadableForAdding(vararg inputs: String) {
        for (input in inputs) {
            assertEquals(input, BoardUrlResult.Unreadable, BoardUrl.parseForAdding(input))
        }
    }

    @Test
    fun `足すときは、キーがないスレッドのURLは読めない`() {
        assertUnreadableForAdding(
            "https://example.com/test/read.cgi",
            "https://example.com/test/read.cgi/",
            "https://example.com/test/read.cgi/board",
            "https://example.com/test/read.cgi/board/",
            "https://example.com/test/r.cgi/board/",
        )
    }

    @Test
    fun `足すときは、キーが半角の数字だけではないスレッドのURLは読めない`() {
        assertUnreadableForAdding(
            "https://example.com/test/read.cgi/board/abcdefghij/",
            "https://example.com/test/read.cgi/board/1234567890a",
            "https://example.com/test/read.cgi/board/-1234567890",
            "https://example.com/test/read.cgi/board/l50",
            "https://example.com/test/read.cgi/board//1234567890",
            "https://example.com/test/r.cgi/board/１２３４５６７８９０/",
            "https://example.com/test/r.cgi/board/123456789%30/",
        )
    }

    @Test
    fun `足すときは、したらばの形のスレッドのURLは読めない`() {
        assertUnreadableForAdding(
            "https://example.com/bbs/read.cgi/anime/11224/1735213138/l50",
            "https://example.com/bbs/r.cgi/anime/11224/1735213138/l50",
        )
    }

    @Test
    fun `足すときは、キーが8桁のスレッドのURLは読めず、9桁より長いキーは読める`() {
        for (cgi in listOf("read.cgi", "r.cgi")) {
            assertUnreadableForAdding("https://example.com/test/$cgi/board/12345678/")

            for (key in listOf("123456789", "1234567890", "12345678901234567890")) {
                val input = "https://example.com/test/$cgi/board/$key/"

                assertEquals(input, "https://example.com/board/", boardForAdding(input).value)
            }
        }
    }

    @Test
    fun `足すときは、CGIのディレクトリがないスレッドのURLは読めない`() {
        assertUnreadableForAdding(
            "https://example.com/read.cgi/board/1234567890/",
            "https://example.com/r.cgi/board/1234567890/",
            "https://example.com/read.cgi/test/read.cgi/board/1234567890/",
        )
    }

    @Test
    fun `足すときは、クエリで板とキーを渡す形は読めない`() {
        assertUnreadableForAdding(
            "https://example.com/test/read.cgi?bbs=board&key=1234567890",
            "https://example.com/test/r.cgi?bbs=board&key=1234567890",
            "https://example.com/test/read.cgi/?bbs=board&key=1234567890",
        )
    }

    @Test
    fun `足すときは、補った板のURLのパスにread_cgiかr_cgiが残るものは読めない`() {
        assertUnreadableForAdding(
            "https://example.com/test/read.cgi/read.cgi/1234567890/",
            "https://example.com/test/read.cgi/r.cgi/1234567890/",
            "https://example.com/test/r.cgi/read.cgi/1234567890/",
        )
    }

    @Test
    fun `足すときは、板の名前と前の部分とCGIのディレクトリの名前が、使えない名前だと読めない`() {
        assertUnreadableForAdding(
            "https://example.com/test/read.cgi//1234567890/",
            "https://example.com/test/read.cgi/.hidden/1234567890/",
            "https://example.com/test/read.cgi/a%2Fb/1234567890/",
            "https://example.com//test/read.cgi/board/1234567890/",
            "https://example.com/../test/read.cgi/board/1234567890/",
            "https://example.com//read.cgi/board/1234567890/",
            "https://example.com/./read.cgi/board/1234567890/",
            "https://example.com/a%2Fb/read.cgi/board/1234567890/",
        )
    }

    @Test
    fun `足すときは、キーの後ろでも、URLの構文として読めないものは読めない`() {
        assertUnreadableForAdding(
            "https://example.com/test/read.cgi/board/1234567890/a b",
            "https://example.com/test/read.cgi/board/1234567890/%zz",
            "https://user@example.com/test/read.cgi/board/1234567890/",
            "https://exa_mple.com/test/read.cgi/board/1234567890/",
            "https://example.com:0/test/read.cgi/board/1234567890/",
        )
    }

    @Test
    fun `足すときは、httpのスレッドのURLは、形にかかわらず、httpsではないという理由を返す`() {
        val inputs =
            listOf(
                "http://example.com/test/read.cgi/board/1234567890/",
                "http://example.com/test/r.cgi/board/1234567890/l50",
                "http://example.com/test/read.cgi/board/",
                "http://example.com/read.cgi?bbs=board&key=1234567890",
            )

        for (input in inputs) {
            assertEquals(input, BoardUrlResult.NotHttps, BoardUrl.parseForAdding(input))
        }
    }

    @Test
    fun `足すときも、スレッドのURLではないものは、parseと同じ結果になる`() {
        val inputs =
            listOf(
                "https://Example.com/board",
                "https://example.com:8443/a/b/index.html?x=1#top",
                "https://example.com/test/READ.CGI/board/1234567890/",
                "https://example.com/test/read.cgix/board/1234567890/",
                "https://example.com/board/dat/123.dat",
                "https://example.com/",
                "https://example.com/b//",
                "http://example.com/board/",
                "example.com/board/",
            )

        for (input in inputs) {
            val expected = BoardUrl.parse(input)
            val actual = BoardUrl.parseForAdding(input)

            if (expected is BoardUrlResult.Valid) {
                assertEquals(input, expected.board.value, boardForAdding(input).value)
                assertEquals(input, expected.board.directoryName, boardForAdding(input).directoryName)
            } else {
                assertEquals(input, expected, actual)
            }
        }
    }

    @Test
    fun `足すときは、補った板のディレクトリの名前が255文字までなら読め、256文字からは読めない`() {
        val atLimit = "a".repeat(255 - "example.com~".length)

        assertEquals(255, boardForAdding("https://example.com/test/read.cgi/$atLimit/1234567890/").directoryName.length)
        assertUnreadableForAdding("https://example.com/test/read.cgi/${atLimit}a/1234567890/")
    }
}
