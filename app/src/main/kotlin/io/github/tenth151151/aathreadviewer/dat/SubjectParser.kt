package io.github.tenth151151.aathreadviewer.dat

import java.io.Reader

/**
 * `subject.txt` の解析。取得や保存はしない。
 * 各行は `<数字のキー>.dat<>タイトル (レス数)` の形で、改行は `\n` (行末の `\r` は取り除く)。行の途中に `\r` がある行は、形に当たらない行として扱う。最後の行のあとの改行は、あってもなくてもよい。
 * 形に当たらない行が 1 つでもある (空行を含む) ときは、ファイル全体を解析できなかったとする。中身が空のときは、空の一覧とする。
 */
object SubjectParser {
    private const val READ_BUFFER_SIZE = 8 * 1024

    // 1 行の長さの上限 (文字数)。改行のない巨大な応答で、巨大な 1 行をメモリに載せないために設ける。
    // 全体の大きさの上限は、読む側 (LimitedInputStream) で掛ける。
    private const val MAX_LINE_LENGTH = 64 * 1024

    // タイトルは、最初の "<>" のあとから、行末の " (数字)" の前まで。この段階では、タイトルの中の "<>" と " (数字)" は残す。
    // "<>" は、あとで DatText.plainText がタグとして外す。" (数字)" は、タイトルに残る。
    // タイトルに行の区切りの文字 (U+0085 など) が入っても当たるよう、"." がそれにも当たるようにする。
    private val LINE = Regex("([0-9]+)\\.dat<>(.*) \\(([0-9]+)\\)", RegexOption.DOT_MATCHES_ALL)

    /**
     * [reader] を 1 行ずつ読んで解析する。[reader] は閉じない。
     * 解析できなかったとき (形に当たらない行がある、レス数が [Int] に収まらない、1 行が [maxLineLength] 文字 (行末の CR を含む) を超えた) は null を返す。
     * 1 行が [maxLineLength] 文字を超えたら、それ以上読まない。
     * [reader] が投げた例外は、捕まえずにそのまま投げる (文字コードの変換の失敗の扱いは、呼び出し側が決める)。
     */
    fun parse(
        reader: Reader,
        maxLineLength: Int = MAX_LINE_LENGTH,
    ): List<SubjectEntry>? {
        val entries = mutableListOf<SubjectEntry>()
        val buffer = CharArray(READ_BUFFER_SIZE)
        val line = StringBuilder()

        fun append(
            from: Int,
            to: Int,
        ): Boolean {
            line.appendRange(buffer, from, to)
            return line.length <= maxLineLength
        }

        // 最後の行のあとの改行で終わるときは、最後に空の行が残る。それは、行ではなく、ファイルの終わりとして扱う。
        fun emit(isLast: Boolean): Boolean {
            if (isLast && line.isEmpty()) return true
            if (line.endsWith('\r')) line.setLength(line.length - 1)
            if (line.contains('\r')) return false
            val entry = toEntry(line.toString()) ?: return false
            entries.add(entry)
            line.setLength(0)
            return true
        }
        while (true) {
            val read = reader.read(buffer)
            if (read < 0) break
            var start = 0
            for (i in 0 until read) {
                if (buffer[i] == '\n') {
                    if (!append(start, i) || !emit(isLast = false)) return null
                    start = i + 1
                }
            }
            if (!append(start, read)) return null
        }
        return if (emit(isLast = true)) entries else null
    }

    private fun toEntry(line: String): SubjectEntry? {
        val match = LINE.matchEntire(line) ?: return null
        val (key, title, count) = match.destructured
        val responseCount = count.toIntOrNull() ?: return null
        return SubjectEntry(key = key, title = DatText.plainText(title), responseCount = responseCount)
    }
}
