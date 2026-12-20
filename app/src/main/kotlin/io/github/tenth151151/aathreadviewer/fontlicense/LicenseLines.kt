package io.github.tenth151151.aathreadviewer.fontlicense

/**
 * ライセンスの文を、表示する行に分ける。先頭の BOM を除き、CRLF と LF のどちらでも分ける。空行は残す。
 * 最後の改行の後ろには、空の行を足さない。
 */
fun licenseLines(text: String): List<String> {
    val lines = text.removePrefix("\uFEFF").lines()
    return if (lines.last().isEmpty()) lines.dropLast(1) else lines
}
