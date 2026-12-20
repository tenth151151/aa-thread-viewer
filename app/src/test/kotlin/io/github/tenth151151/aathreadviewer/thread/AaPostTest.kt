package io.github.tenth151151.aathreadviewer.thread

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AaPostTest {
    @Test
    fun `AA の文字が 4 つ続く行は AA の行`() {
        assertTrue(isAaLine("////"))
    }

    @Test
    fun `AA の文字が 3 つ続く行は AA の行ではない`() {
        assertFalse(isAaLine("///"))
    }

    @Test
    fun `半角の英数字は AA の文字ではない`() {
        for (cp in listOf(0x30, 0x39, 0x41, 0x5A, 0x61, 0x7A)) {
            assertFalse(cp.toString(16), isAaLine(fourOf(cp)))
        }
    }

    @Test
    fun `半角の英数字の範囲のすぐ外の記号は AA の文字`() {
        // '/' は '0' の 1 つ前、':' は '9' の 1 つ後、'@' は 'A' の 1 つ前、'[' は 'Z' の 1 つ後、'`' は 'a' の 1 つ前、'{' は 'z' の 1 つ後。
        for (symbol in listOf("/", ":", "@", "[", "`", "{")) {
            assertTrue(symbol, isAaLine(symbol.repeat(4)))
        }
    }

    @Test
    fun `全角の英数字は AA の文字ではない`() {
        for (cp in listOf(0xFF10, 0xFF19, 0xFF21, 0xFF3A, 0xFF41, 0xFF5A)) {
            assertFalse(cp.toString(16), isAaLine(fourOf(cp)))
        }
    }

    @Test
    fun `全角の英数字の範囲のすぐ外の文字は AA の文字`() {
        // U+FF0F は '０' の 1 つ前、U+FF1A は '９' の 1 つ後、U+FF20 は 'Ａ' の 1 つ前、U+FF3B は 'Ｚ' の 1 つ後、U+FF40 は 'ａ' の 1 つ前、U+FF5B は 'ｚ' の 1 つ後。
        for (cp in listOf(0xFF0F, 0xFF1A, 0xFF20, 0xFF3B, 0xFF40, 0xFF5B)) {
            assertTrue(cp.toString(16), isAaLine(fourOf(cp)))
        }
    }

    @Test
    fun `ひらがなとカタカナは長音と中点を含めて AA の文字ではない`() {
        for (cp in listOf(0x3040, 0x30FC, 0x30FB, 0x30FF)) {
            assertFalse(cp.toString(16), isAaLine(fourOf(cp)))
        }
    }

    @Test
    fun `ひらがなとカタカナの範囲のすぐ外の文字は AA の文字`() {
        // U+303F は U+3040 の 1 つ前、U+3100 は U+30FF の 1 つ後。
        for (cp in listOf(0x303F, 0x3100)) {
            assertTrue(cp.toString(16), isAaLine(fourOf(cp)))
        }
    }

    @Test
    fun `半角カタカナは AA の文字ではない`() {
        for (cp in listOf(0xFF66, 0xFF9F)) {
            assertFalse(cp.toString(16), isAaLine(fourOf(cp)))
        }
    }

    @Test
    fun `半角カタカナの範囲のすぐ外の文字は AA の文字`() {
        // U+FF65 は U+FF66 の 1 つ前、U+FFA0 は U+FF9F の 1 つ後。
        for (cp in listOf(0xFF65, 0xFFA0)) {
            assertTrue(cp.toString(16), isAaLine(fourOf(cp)))
        }
    }

    @Test
    fun `漢字は AA の文字ではない`() {
        // 拡張 A の先頭と末尾、基本の先頭と末尾、互換漢字の先頭と末尾、サロゲートペアになる U+20000 と U+2FFFF。
        val kanji = listOf(0x3400, 0x4DBF, 0x4E00, 0x9FFF, 0xF900, 0xFAFF, 0x20000, 0x2FFFF)
        for (cp in kanji) {
            assertFalse(cp.toString(16), isAaLine(fourOf(cp)))
        }
    }

    @Test
    fun `漢字の範囲のすぐ外の文字は AA の文字`() {
        // 範囲の 1 つ前と 1 つ後。U+4DC0 から U+4DFF は易経の記号、U+A000 は彝文字、U+30000 は拡張 G。
        val outside = listOf(0x33FF, 0x4DC0, 0x4DFF, 0xA000, 0xF8FF, 0xFB00, 0x1FFFF, 0x30000)
        for (cp in outside) {
            assertTrue(cp.toString(16), isAaLine(fourOf(cp)))
        }
    }

    @Test
    fun `読点と句点と繰り返し記号は AA の文字ではない`() {
        for (cp in listOf(0x3001, 0x3002, 0x3005, 0x3006, 0x3007)) {
            assertFalse(cp.toString(16), isAaLine(fourOf(cp)))
        }
    }

    @Test
    fun `句読点の範囲のすぐ外の記号は AA の文字`() {
        // U+3000 は空白なので使わず、U+3004 は 〄 、U+3008 は 〈 で、どれも文章の文字に入らない。
        for (cp in listOf(0x3004, 0x3008)) {
            assertTrue(cp.toString(16), isAaLine(fourOf(cp)))
        }
    }

    @Test
    fun `セリフによく出る全角の記号は AA の文字ではない`() {
        // ！ ？ 「 」 『 』 …
        for (cp in listOf(0xFF01, 0xFF1F, 0x300C, 0x300D, 0x300E, 0x300F, 0x2026)) {
            assertFalse(cp.toString(16), isAaLine(fourOf(cp)))
        }
    }

    @Test
    fun `セリフの記号の範囲のすぐ外の文字は AA の文字`() {
        // U+300B は U+300C の 1 つ前、U+3010 は U+300F の 1 つ後、U+FF02 は U+FF01 の 1 つ後、U+FF1E は U+FF1F の 1 つ前、
        // U+2025 は U+2026 の 1 つ前、U+2027 は U+2026 の 1 つ後。
        for (cp in listOf(0x300B, 0x3010, 0xFF02, 0xFF1E, 0x2025, 0x2027)) {
            assertFalse(cp.toString(16), Character.isSpaceChar(cp) || Character.isISOControl(cp))
            assertTrue(cp.toString(16), isAaLine(fourOf(cp)))
        }
    }

    @Test
    fun `セリフの行が続く文章のレスは AA のレスではない`() {
        assertFalse(isAaPost(resource("prose_with_lines.txt")))
    }

    @Test
    fun `半角の空白は AA の文字に数えない`() {
        assertFalse(isAaLine("/ / /"))
        assertFalse(isAaLine("          "))
    }

    @Test
    fun `空白をはさんでも AA の文字の連続は切れない`() {
        assertTrue(isAaLine("/ / / /"))
    }

    @Test
    fun `全角の空白と NBSP と制御文字も数えず連続も切らない`() {
        for (blank in listOf("\u3000", "\u00A0", "\u2007", "\u202F", "\t", "\r", "\u0000")) {
            assertFalse(blank, isAaLine("/$blank/$blank/"))
            assertTrue(blank, isAaLine("/$blank/$blank/$blank/"))
        }
    }

    @Test
    fun `文章の文字は連続を切る`() {
        assertFalse(isAaLine("///あ///"))
    }

    @Test
    fun `サロゲートペアの文字は 1 文字に数える`() {
        val emoji = String(Character.toChars(0x1F600))
        assertFalse(isAaLine(emoji.repeat(3)))
        assertTrue(isAaLine(emoji.repeat(4)))
    }

    @Test
    fun `空白を除いて 8 文字あり AA の文字が文章の文字と同数なら AA の行`() {
        assertTrue(isAaLine("/あ/あ/あ/あ"))
    }

    @Test
    fun `空白を除いて 7 文字しかない行は AA の文字が同数以上でも AA の行ではない`() {
        // AA の文字 4 つに文章の文字 3 つ。
        assertFalse(isAaLine("/あ/あ/あ/"))
    }

    @Test
    fun `空白は 8 文字に数えない`() {
        assertFalse(isAaLine("/あ/ あ/ あ/   "))
    }

    @Test
    fun `AA の文字が文章の文字より 2 つ少ない行は AA の行ではない`() {
        // AA の文字 3 つに文章の文字 5 つ。
        assertFalse(isAaLine("/あ/あ/あああ"))
    }

    @Test
    fun `AA の文字が文章の文字より 1 つ少ない行は AA の行ではない`() {
        // AA の文字 4 つに文章の文字 5 つ。連続は 4 つに届かない。
        assertFalse(isAaLine("/あ/あ/あ/ああ"))
    }

    @Test
    fun `AA の文字が文章の文字より多い行は AA の行`() {
        // AA の文字 5 つに文章の文字 3 つ。連続は 4 つに届かない。
        assertTrue(isAaLine("/あ/あ/あ//"))
    }

    @Test
    fun `AA の行が 4 行あり全体の 1 4 を超えるレスは AA のレス`() {
        assertTrue(isAaPost(post(aaLines = 4, totalLines = 15)))
    }

    @Test
    fun `AA の行が 4 行あってもちょうど全体の 1 4 のレスは AA のレスではない`() {
        assertFalse(isAaPost(post(aaLines = 4, totalLines = 16)))
    }

    @Test
    fun `AA の行が 3 行のレスは全体の 1 4 を大きく超えても AA のレスではない`() {
        // 3 行でも 8 行の 1 4 は超えるが、半分は超えない。4 行ならどちらの数でも 1 4 を超える。
        assertFalse(isAaPost(post(aaLines = 3, totalLines = 8)))
        assertTrue(isAaPost(post(aaLines = 4, totalLines = 8)))
    }

    @Test
    fun `全体が 4 行を超え AA の行が半分を超えるレスは AA の行が 4 行に届かなくても AA のレス`() {
        assertTrue(isAaPost(post(aaLines = 3, totalLines = 5)))
    }

    @Test
    fun `AA の行がちょうど半分のレスは AA のレスではない`() {
        assertFalse(isAaPost(post(aaLines = 3, totalLines = 6)))
    }

    @Test
    fun `全体が 4 行のレスは AA の行が半分を超えても AA のレスではない`() {
        assertFalse(isAaPost(post(aaLines = 3, totalLines = 4)))
    }

    @Test
    fun `空行も全体の行数に数える`() {
        val aaLines = List(4) { "////" }

        assertTrue(isAaPost((aaLines + List(11) { "" }).joinToString("\n")))
        assertFalse(isAaPost((aaLines + List(12) { "" }).joinToString("\n")))
    }

    @Test
    fun `末尾の改行がつくと全体の行数が 1 行増える`() {
        val aaLines = List(4) { "////" } + List(10) { "ああ" }

        assertTrue(isAaPost(aaLines.joinToString("\n") + "\n"))
        assertFalse(isAaPost((aaLines + "ああ").joinToString("\n") + "\n"))
    }

    @Test
    fun `空の本文は AA のレスではない`() {
        assertFalse(isAaPost(""))
    }

    @Test
    fun `句読点の多い文章は AA のレスではない`() {
        assertFalse(isAaPost(List(6) { "、。、。、。、。、。" }.joinToString("\n")))
    }

    @Test
    fun `CRLF の改行でも行末の CR は数えない`() {
        assertTrue(isAaPost(post(aaLines = 4, totalLines = 15).replace("\n", "\r\n")))
    }

    @Test
    fun `絵になっている AA の本文は AA のレス`() {
        assertTrue(isAaPost(resource("picture.txt")))
    }

    @Test
    fun `句読点を含む文章の本文は AA のレスではない`() {
        assertFalse(isAaPost(resource("prose.txt")))
    }

    @Test
    fun `文章に顔文字が 1 行あるだけの本文は AA のレスではない`() {
        assertFalse(isAaPost(resource("prose_with_face.txt")))
    }

    @Test
    fun `異体字セレクタは文字数に数えず、連続も切らない`() {
        val heart = "\u2764\uFE0F"
        assertFalse(isAaLine(heart + heart))
        assertFalse(isAaLine(cps(0x2764, 0xE0101, 0x2764, 0xE0101)))
        // 切らないので、前後の AA の文字と続けて数える。
        assertTrue(isAaLine("//\uFE0F//"))
    }

    @Test
    fun `肌の色は文字数に数えず、連続も切らない`() {
        val thumbs = cps(0x1F44D, 0x1F3FD)
        assertFalse(isAaLine(thumbs + thumbs))
        assertTrue(isAaLine("//" + cps(0x1F3FB) + "//"))
        assertTrue(isAaLine("//" + cps(0x1F3FF) + "//"))
    }

    @Test
    fun `囲みのキーは文字数に数えず、連続も切らない`() {
        val key = "#\uFE0F\u20E3"
        assertFalse(isAaLine(key + key))
        assertTrue(isAaLine("//\u20E3//"))
    }

    @Test
    fun `タグの文字は文字数に数えず、連続も切らない`() {
        val england = cps(0x1F3F4, 0xE0067, 0xE0062, 0xE0065, 0xE006E, 0xE0067, 0xE007F)
        assertFalse(isAaLine(england))
        assertTrue(isAaLine("//" + cps(0xE0020) + "//"))
        assertTrue(isAaLine("//" + cps(0xE007F) + "//"))
    }

    @Test
    fun `ZWJ でつないだ絵文字は 1 文字と数える`() {
        val family = cps(0x1F468, 0x200D, 0x1F469, 0x200D, 0x1F467, 0x200D, 0x1F466)
        assertFalse(isAaLine(family))
        assertFalse(isAaLine(family + family + family))
    }

    @Test
    fun `ZWJ の直後でも、文章の文字と空白は今までどおりに数える`() {
        // 文章の文字は連続を切る。
        assertFalse(isAaLine("//\u200Dあ//"))
        // 空白のあとの文字は、前の絵文字の続きにしない。
        assertTrue(isAaLine("//\u200D //"))
    }

    @Test
    fun `国旗は 2 つの地域指示記号で 1 文字と数える`() {
        val jp = cps(0x1F1EF, 0x1F1F5)
        val us = cps(0x1F1FA, 0x1F1F8)
        assertFalse(isAaLine(jp + us))
        assertFalse(isAaLine(jp + us + jp))
    }

    @Test
    fun `組にならない地域指示記号は 1 文字と数える`() {
        val jp = cps(0x1F1EF, 0x1F1F5)
        val lone = cps(0x1F1FA)
        assertTrue(isAaLine(jp + lone + "//"))
        assertFalse(isAaLine(jp + lone + "/"))
    }

    @Test
    fun `別々の絵文字が 4 つ続く行は AA の行`() {
        assertTrue(isAaLine(cps(0x1F600, 0x1F601, 0x1F602, 0x1F603)))
        assertTrue(isAaLine("\u2764\uFE0F".repeat(4)))
        assertTrue(isAaLine(cps(0x1F1EF, 0x1F1F5).repeat(4)))
    }

    @Test
    fun `絵文字が 2 つ付いた行が 4 行ある文章は AA のレスではない`() {
        val line = "ありがとう\u2764\uFE0F\u2764\uFE0F"
        assertFalse(isAaLine(line))
        assertFalse(isAaPost(List(4) { line }.joinToString("\n")))
    }

    private fun cps(vararg codePoints: Int): String = codePoints.joinToString("") { String(Character.toChars(it)) }

    private fun fourOf(cp: Int): String = String(Character.toChars(cp)).repeat(4)

    private fun resource(name: String): String = requireNotNull(javaClass.getResource("/aa/$name")) { name }.readText(Charsets.UTF_8)

    private fun post(
        aaLines: Int,
        totalLines: Int,
    ): String = (List(aaLines) { "////" } + List(totalLines - aaLines) { "ああ" }).joinToString("\n")
}
