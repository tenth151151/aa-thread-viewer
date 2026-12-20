package io.github.tenth151151.aathreadviewer.thread

// 試作: レスの本文が AA かどうかを、文字の種類と行の数で見分ける。
// 空白は数えず、連続も切らない。空白は、Unicode の空白と NBSP と全角の空白。

private const val MIN_AA_RUN = 4
private const val MIN_AA_LINE_LENGTH = 8
private const val MIN_AA_LINES_SHORT = 4
private const val LONG_POST_LINES = 4

private fun isSpace(cp: Int): Boolean = cp == 0x00A0 || cp == 0x3000 || Character.isWhitespace(cp) || Character.isSpaceChar(cp)

// 英数字 (半角と全角)、ひらがな、カタカナ (半角を含む)、漢字。
private fun isTextChar(cp: Int): Boolean =
    when (cp) {
        in 0x30..0x39, in 0x41..0x5A, in 0x61..0x7A -> true

        // 全角の英数字。
        in 0xFF10..0xFF19, in 0xFF21..0xFF3A, in 0xFF41..0xFF5A -> true

        // ひらがな、カタカナ (長音と中点を含む)、半角カタカナ。
        in 0x3040..0x30FF, in 0xFF66..0xFF9F -> true

        // 漢字と、日本語の句読点 (、。々〆〇)。
        in 0x4E00..0x9FFF, in 0x3400..0x4DBF, in 0xF900..0xFAFF, in 0x20000..0x2FFFF -> true

        0x3001, 0x3002, 0x3005, 0x3006, 0x3007 -> true

        else -> false
    }

// AA の文字。空白でも、上の文章の文字でもない文字。制御文字は数えない。
internal fun isAaChar(cp: Int): Boolean = !isSpace(cp) && !isTextChar(cp) && !Character.isISOControl(cp)

internal fun isAaLine(line: String): Boolean {
    var aa = 0
    var other = 0
    var run = 0
    var maxRun = 0
    var i = 0
    while (i < line.length) {
        val cp = line.codePointAt(i)
        i += Character.charCount(cp)
        if (isSpace(cp) || Character.isISOControl(cp)) continue
        if (isAaChar(cp)) {
            aa++
            run++
            if (run > maxRun) maxRun = run
        } else {
            other++
            run = 0
        }
    }
    if (maxRun >= MIN_AA_RUN) return true
    return aa + other >= MIN_AA_LINE_LENGTH && aa >= other
}

// 行は `\n` で分け、空の行も数える。
fun prototypeIsAa(body: String): Boolean {
    val lines = body.split('\n')
    val total = lines.size
    val aaLines = lines.count { isAaLine(it) }
    return (aaLines >= MIN_AA_LINES_SHORT && aaLines * 4 > total) ||
        (total > LONG_POST_LINES && aaLines * 2 > total)
}
