package io.github.tenth151151.aathreadviewer.dat

import java.io.Reader

/**
 * `SETTING.TXT` の解析。取得や保存はしない。
 * 空の行を除くすべての行が `KEY=VALUE` (キーは `[A-Za-z0-9_]+`) の形のときだけ、解析できたとする。
 * 行末の CR (CRLF) は取り除くが、行の途中に CR がある (改行が CR だけで、1 行につながった) ときは、解析できなかったとする。
 */
object SettingParser {
    private const val TITLE_KEY = "BBS_TITLE"
    private const val READ_BUFFER_SIZE = 8 * 1024

    // 1 行の長さの上限 (文字数)。改行のない巨大な応答で、巨大な 1 行をメモリに載せないために設ける。
    // 実際の SETTING.TXT の 1 行は数十文字なので、dat の上限 (1024 * 1024 文字) より小さくする。
    // 全体の大きさの上限は、読む側 (LimitedInputStream) で掛ける。
    private const val MAX_LINE_LENGTH = 64 * 1024

    /**
     * [reader] を 1 行ずつ読み、`BBS_TITLE` の値を取り出す。[reader] は閉じない。
     * 解析できなかったとき (形が違う行がある、行が 1 つもない、1 行が [maxLineLength] 文字を超えた) は null を返す。
     * 1 行が [maxLineLength] 文字 (行末の CR を含む) を超えたら、それ以上読まない。
     */
    fun parse(
        reader: Reader,
        maxLineLength: Int = MAX_LINE_LENGTH,
    ): SettingTxt? {
        var lineCount = 0
        var title: String? = null
        var titleFound = false
        var valid = true

        fun onLine(line: String) {
            if (line.isEmpty()) return
            if (line.contains('\r')) {
                valid = false
                return
            }
            val separator = line.indexOf('=')
            if (separator <= 0 || !line.substring(0, separator).all(::isKeyChar)) {
                valid = false
                return
            }
            lineCount++
            if (!titleFound && line.startsWith("$TITLE_KEY=")) {
                titleFound = true
                title = line.substring(separator + 1).takeIf { it.isNotBlank() }
            }
        }

        val buffer = CharArray(READ_BUFFER_SIZE)
        val line = StringBuilder()

        fun append(
            from: Int,
            to: Int,
        ): Boolean {
            line.appendRange(buffer, from, to)
            return line.length <= maxLineLength
        }

        fun emit() {
            if (line.endsWith('\r')) line.setLength(line.length - 1)
            onLine(line.toString())
            line.setLength(0)
        }
        while (valid) {
            val read = reader.read(buffer)
            if (read < 0) break
            var start = 0
            for (i in 0 until read) {
                if (buffer[i] == '\n') {
                    if (!append(start, i)) return null
                    emit()
                    start = i + 1
                }
            }
            if (!append(start, read)) return null
        }
        if (valid) emit()
        return if (valid && lineCount > 0) SettingTxt(boardTitle = title) else null
    }

    private fun isKeyChar(c: Char): Boolean = c in 'A'..'Z' || c in 'a'..'z' || c in '0'..'9' || c == '_'
}
