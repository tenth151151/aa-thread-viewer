package io.github.tenth151151.aathreadviewer.fontlicense

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class LicenseLinesTest {
    @Test
    fun `LFで行に分ける`() {
        assertEquals(listOf("a", "b"), licenseLines("a\nb"))
    }

    @Test
    fun `CRLFで行に分ける`() {
        assertEquals(listOf("a", "b"), licenseLines("a\r\nb"))
    }

    @Test
    fun `CRLFとLFが混ざっていても行に分ける`() {
        assertEquals(listOf("a", "b", "c"), licenseLines("a\r\nb\nc"))
    }

    @Test
    fun `先頭のBOMを除く`() {
        assertEquals(listOf("a", "b"), licenseLines("\uFEFFa\r\nb"))
    }

    @Test
    fun `先頭以外のBOMは残す`() {
        assertEquals(listOf("a\uFEFFb"), licenseLines("a\uFEFFb"))
    }

    @Test
    fun `途中の空行を残す`() {
        assertEquals(listOf("a", "", "b"), licenseLines("a\r\n\r\nb"))
    }

    @Test
    fun `最後の改行の後ろに空の行を足さない`() {
        assertEquals(listOf("a", "b"), licenseLines("a\r\nb\r\n"))
    }

    @Test
    fun `最後の改行が2つ続くときは空行を1つ残す`() {
        assertEquals(listOf("a", ""), licenseLines("a\r\n\r\n"))
    }

    @Test
    fun `空の文字列は行がない`() {
        assertEquals(emptyList<String>(), licenseLines(""))
    }

    @Test
    fun `同梱のライセンスの行をつなぐと元の文になる`() {
        // 単体テストの作業ディレクトリは app/ である。
        val bytes = File("src/main/res/raw/ipa_font_license_agreement_v1_0.txt").readBytes()
        val original = bytes.toString(Charsets.UTF_8).removePrefix("\uFEFF").replace("\r\n", "\n")

        val lines = licenseLines(bytes.toString(Charsets.UTF_8))

        assertEquals(original, lines.joinToString("\n", postfix = "\n"))
        assertTrue(lines.dropLastWhile { it.isEmpty() }.last().endsWith("This Agreement shall be construed under the laws of Japan."))
    }
}
