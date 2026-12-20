package io.github.tenth151151.aathreadviewer.thread

// AA のレスを見分ける条件の値 (行数や割合など) は、83 レスを人の目と比べて 80 レスが合った条件で決めた。
// 外れたのは、短い AA と、文章に AA が混ざったレスだった。
// その比べ方では、`！` `？` `「` `」` `『` `』` `…` を AA の文字に数えていた。今の条件 (この 7 文字を文章の文字に数える) では、比べ直していない。
// 絵文字を 1 文字と数える今の条件 (異体字セレクタなどを数えず、国旗を 1 文字にする) も、比べ直していない。

/** AA の文字が続いたときに、AA の行とする最小の文字数。 */
private const val AA_RUN_LENGTH = 4

/** 空白と制御文字を除いた文字数が、この数以上の行は、文字の割合で AA の行かを決める。 */
private const val AA_MIN_CHARS_FOR_RATIO = 8

/** AA の行がこの数に届かないレスは、全体が 4 行を超えて半分を超える場合を除き、AA のレスにしない。 */
private const val AA_MIN_LINES = 4

/** この行数より多いレスは、AA の行が半分を超えれば、AA の行が [AA_MIN_LINES] 未満でも AA のレスにする。 */
private const val AA_HALF_RULE_MIN_TOTAL_LINES = 4

/**
 * レスの本文 [body] が AA かを返す。
 *
 * 行は `\n` で分け、空行も行数に数える。末尾が `\n` の本文は、その後ろの空の行も数える。
 * AA の行が [AA_MIN_LINES] 行以上で全体の行数の 1/4 を超えるか、全体が 4 行を超えて AA の行が半分を超えるときに、AA のレスとする。
 * AA の行が半分を超える条件は、AA の行が 4 行以上のときは 1/4 の条件に含まれるので、AA の行が 3 行で全体が 5 行のときだけに効く。
 */
internal fun isAaPost(body: String): Boolean {
    val lines = body.split('\n')
    val aaLines = lines.count { isAaLine(it) }
    val overQuarter = aaLines >= AA_MIN_LINES && aaLines * 4 > lines.size
    val overHalf = lines.size > AA_HALF_RULE_MIN_TOTAL_LINES && aaLines * 2 > lines.size
    return overQuarter || overHalf
}

/**
 * 1 行 [line] が AA の行かを返す。
 *
 * 文字はコードポイントで数える。空白 (NBSP などの Unicode の空白を含む) と制御文字は、文字数に数えず、連続も切らない。
 * 見た目で 1 つの絵文字になる並びは、1 文字と数える。
 * 絵文字の部品 (異体字セレクタ、ZWJ、肌の色、囲みのキー、タグの文字) は、空白と同じく文字数に数えず、連続も切らない。
 * ZWJ の直後の、文章の文字でも空白でもない文字は、前の絵文字の続きとして数えず、連続も切らない。
 * 国旗 (地域指示記号の 2 つ組) は 2 つで 1 文字と数え、組にならない 1 つは 1 文字と数える。
 * AA の文字が [AA_RUN_LENGTH] 以上続くか、空白と制御文字を除いて [AA_MIN_CHARS_FOR_RATIO] 文字以上あり、
 * AA の文字が文章の文字と同数以上のとき、AA の行とする。
 */
internal fun isAaLine(line: String): Boolean {
    var run = 0
    var aaCount = 0
    var proseCount = 0
    var afterZwj = false
    var openRegionalIndicator = false
    for (cp in line.codePoints().toArray()) {
        if (isEmojiPart(cp)) {
            if (cp == ZWJ) afterZwj = true
            continue
        }
        val continuesEmoji = afterZwj
        val closesFlag = openRegionalIndicator && isRegionalIndicator(cp)
        afterZwj = false
        openRegionalIndicator = false
        if (isBlank(cp)) continue
        if (isProseChar(cp)) {
            run = 0
            proseCount++
            continue
        }
        if (continuesEmoji || closesFlag) continue
        openRegionalIndicator = isRegionalIndicator(cp)
        run++
        aaCount++
        if (run >= AA_RUN_LENGTH) return true
    }
    return aaCount + proseCount >= AA_MIN_CHARS_FOR_RATIO && aaCount >= proseCount
}

private const val ZWJ = 0x200D

/** 絵文字の部品か。異体字セレクタ、ZWJ、肌の色、囲みのキー、タグの文字。 */
private fun isEmojiPart(cp: Int): Boolean =
    cp in 0xFE00..0xFE0F || cp in 0xE0100..0xE01EF || cp == ZWJ || cp in 0x1F3FB..0x1F3FF || cp == 0x20E3 || cp in 0xE0020..0xE007F

/** 国旗を作る地域指示記号か。 */
private fun isRegionalIndicator(cp: Int): Boolean = cp in 0x1F1E6..0x1F1FF

/**
 * 文章の文字か。半角と全角の英数字、ひらがな、カタカナ (`ー` と `・` を含む)、半角カタカナ、漢字、`、` `。` `々` `〆` `〇`、
 * セリフによく出る全角の `！` `？` `「` `」` `『` `』` `…`。
 * セリフの多い文章のレスを、AA とまちがえないように、この 7 文字は文章の文字に入れる。ほかの記号 (U+FF08、U+FF09 の丸括弧、U+FF5E の波線など) は AA の文字のまま。
 */
private fun isProseChar(cp: Int): Boolean =
    cp in 0x30..0x39 || cp in 0x41..0x5A || cp in 0x61..0x7A ||
        cp in 0xFF10..0xFF19 || cp in 0xFF21..0xFF3A || cp in 0xFF41..0xFF5A ||
        cp in 0x3040..0x30FF || cp in 0xFF66..0xFF9F ||
        cp in 0x3400..0x4DBF || cp in 0x4E00..0x9FFF || cp in 0xF900..0xFAFF || cp in 0x20000..0x2FFFF ||
        cp == 0x3001 || cp == 0x3002 || cp == 0x3005 || cp == 0x3006 || cp == 0x3007 ||
        cp == 0xFF01 || cp == 0xFF1F || cp in 0x300C..0x300F || cp == 0x2026

/** 空白か制御文字か。Unicode の空白 (NBSP と全角の空白を含む) と ISO の制御文字を空白とする。 */
private fun isBlank(cp: Int): Boolean = Character.isSpaceChar(cp) || Character.getType(cp) == Character.CONTROL.toInt()
